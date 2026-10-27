package uy.carga.tse.logica.dashboard;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Consultas agregadas del dashboard. Son SQL nativo y no Jakarta Data porque
 * usan funciones de PostGIS sobre columnas geography (ST_DWithin, en metros) y
 * date_trunc, que HQL no expresa, y porque las condiciones se agregan solo si
 * el filtro esta presente (un parametro null en SQL nativo no tiene tipo y
 * PostgreSQL lo rechaza).
 * <p>
 * Las condiciones son fragmentos fijos de esta clase; los valores del usuario
 * van siempre como parametros.
 */
@Stateless
public class DashboardConsultas {

    // Centro de una zona como geography, para medir en metros. {p} es el
    // prefijo de los parametros (origen o destino)
    private static final String CENTRO =
        "cast(ST_SetSRID(ST_MakePoint(:{p}Longitud, :{p}Latitud), 4326)" +
        " as geography)";

    @PersistenceContext
    EntityManager em;

    /**
     * Empresas activas y, de ellas, las que tienen el permiso vigente a esa
     * fecha (vale hasta el dia de vencimiento inclusive).
     */
    public ConteoHabilitacion empresas(LocalDate fecha) {
        Object[] fila = (Object[]) em
            .createNativeQuery(
                "select count(*), count(*) filter (" +
                    " where p.fecha_vencimiento >= :fecha)" +
                    " from empresas e" +
                    " left join permisos p on p.empresa_id = e.id" +
                    " where e.fecha_baja is null"
            )
            .setParameter("fecha", fecha)
            .getSingleResult();
        return new ConteoHabilitacion(entero(fila[0]), entero(fila[1]));
    }

    /**
     * Vehiculos de empresas activas y, de ellos, los que tienen PNC e ITV
     * vigentes a esa fecha (el mismo criterio que la auditoria de tracking).
     */
    public ConteoHabilitacion vehiculos(LocalDate fecha) {
        Object[] fila = (Object[]) em
            .createNativeQuery(
                "select count(*), count(*) filter (" +
                    " where pnc.fecha_vencimiento >= :fecha" +
                    " and itv.fecha_vencimiento >= :fecha)" +
                    " from vehiculos v" +
                    " join empresas e on e.id = v.empresa_id" +
                    " left join permisos_nacionales_circulacion pnc" +
                    " on pnc.vehiculo_id = v.id" +
                    " left join inspecciones_tecnicas_vehiculares itv" +
                    " on itv.vehiculo_id = v.id" +
                    " where e.fecha_baja is null"
            )
            .setParameter("fecha", fecha)
            .getSingleResult();
        return new ConteoHabilitacion(entero(fila[0]), entero(fila[1]));
    }

    /**
     * Viajes finalizados (por la fecha de la guia) agrupados en intervalos.
     * Solo devuelve los intervalos con viajes. Incluye los de empresas dadas
     * de baja: el viaje se hizo igual.
     */
    public List<FilaViajes> viajesPorPeriodo(
        FiltroDashboard filtro,
        Granularidad granularidad
    ) {
        Map<String, Object> parametros = new HashMap<>();
        // cast a timestamp (sin zona): date_trunc sobre un date lo pasaria a
        // timestamptz con la zona de la sesion
        StringBuilder sql = new StringBuilder(
            "select to_char(date_trunc('" +
                granularidad.unidadSql() +
                "', cast(g.fecha as timestamp)), 'YYYY-MM-DD')," +
                " count(*), coalesce(sum(g.peso_carga), 0)" +
                " from guias g"
        );
        condicionesViajes(sql, parametros, filtro);
        sql.append(" group by 1 order by 1");
        return filas(sql, parametros)
            .stream()
            .map(f ->
                new FilaViajes(
                    LocalDate.parse((String) f[0]),
                    entero(f[1]),
                    decimal(f[2])
                )
            )
            .toList();
    }

    /** Viajes finalizados y carga transportada, por rubro de la empresa. */
    public List<FilaRubro> volumenPorRubro(FiltroDashboard filtro) {
        Map<String, Object> parametros = new HashMap<>();
        StringBuilder sql = new StringBuilder(
            "select e.rubro, count(*), coalesce(sum(g.peso_carga), 0)" +
                " from guias g join empresas e on e.id = g.empresa_id"
        );
        condicionesViajes(sql, parametros, filtro);
        sql.append(" group by e.rubro");
        return filas(sql, parametros)
            .stream()
            .map(f ->
                new FilaRubro(
                    Rubro.valueOf((String) f[0]),
                    entero(f[1]),
                    decimal(f[2])
                )
            )
            .toList();
    }

    /**
     * Infracciones detectadas (creadas) entre inicio inclusive y fin
     * exclusive, por tipo y estado. Si el filtro es por tipo de carga o zonas,
     * solo cuentan las que tienen guia en la evidencia (guiaId) y esa guia
     * cumple el filtro.
     */
    public List<FilaInfracciones> infracciones(
        FiltroDashboard filtro,
        Instant inicio,
        Instant fin
    ) {
        Map<String, Object> parametros = new HashMap<>();
        StringBuilder sql = new StringBuilder(
            "select i.tipo, i.estado, count(*) from infracciones i"
        );
        if (filtro.filtraPorGuia()) {
            // Se compara como texto: un guiaId mal formado no rompe la
            // consulta, simplemente no matchea
            sql.append(
                " join guias g on cast(g.id as text) = i.evidencia ->> 'guiaId'"
            );
        }
        sql.append(" where i.creado >= :inicio and i.creado < :fin");
        parametros.put("inicio", inicio);
        parametros.put("fin", fin);
        if (filtro.filtraPorGuia()) {
            condicionesGuia(sql, parametros, filtro);
        }
        sql.append(" group by i.tipo, i.estado");
        return filas(sql, parametros)
            .stream()
            .map(f ->
                new FilaInfracciones(
                    TipoInfraccion.valueOf((String) f[0]),
                    EstadoInfraccion.valueOf((String) f[1]),
                    entero(f[2])
                )
            )
            .toList();
    }

    /** Guias finalizadas en el periodo que cumplen el filtro. */
    private static void condicionesViajes(
        StringBuilder sql,
        Map<String, Object> parametros,
        FiltroDashboard filtro
    ) {
        sql.append(
            " where g.estado = :estado and g.fecha >= :desde" +
                " and g.fecha <= :hasta"
        );
        parametros.put("estado", EstadoGuia.FINALIZADA.name());
        parametros.put("desde", filtro.desde());
        parametros.put("hasta", filtro.hasta());
        condicionesGuia(sql, parametros, filtro);
    }

    /** Tipo de carga y zonas de origen y destino de la guia g. */
    private static void condicionesGuia(
        StringBuilder sql,
        Map<String, Object> parametros,
        FiltroDashboard filtro
    ) {
        if (!filtro.tiposCarga().isEmpty()) {
            sql.append(" and g.tipo_carga in (:tiposCarga)");
            parametros.put(
                "tiposCarga",
                filtro.tiposCarga().stream().map(TipoCarga::name).toList()
            );
        }
        condicionZona(
            sql,
            parametros,
            "g.ubicacion_origen",
            "origen",
            filtro.zonaOrigen()
        );
        condicionZona(
            sql,
            parametros,
            "g.ubicacion_destino",
            "destino",
            filtro.zonaDestino()
        );
    }

    /** El punto de la columna esta a menos del radio del centro de la zona. */
    private static void condicionZona(
        StringBuilder sql,
        Map<String, Object> parametros,
        String columna,
        String prefijo,
        FiltroDashboard.Zona zona
    ) {
        if (zona == null) {
            return;
        }
        sql.append(" and ST_DWithin(")
            .append(columna)
            .append(", ")
            .append(CENTRO.replace("{p}", prefijo))
            .append(", :")
            .append(prefijo)
            .append("Metros)");
        parametros.put(prefijo + "Latitud", zona.latitud());
        parametros.put(prefijo + "Longitud", zona.longitud());
        parametros.put(prefijo + "Metros", zona.radioMetros());
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> filas(
        StringBuilder sql,
        Map<String, Object> parametros
    ) {
        Query consulta = em.createNativeQuery(sql.toString());
        parametros.forEach(consulta::setParameter);
        return consulta.getResultList();
    }

    private static long entero(Object valor) {
        return valor == null ? 0 : ((Number) valor).longValue();
    }

    private static BigDecimal decimal(Object valor) {
        if (valor == null) {
            return BigDecimal.ZERO;
        }
        if (valor instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(valor.toString());
    }
}
