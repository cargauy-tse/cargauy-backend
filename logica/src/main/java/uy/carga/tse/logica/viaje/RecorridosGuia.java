package uy.carga.tse.logica.viaje;

import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import uy.carga.tse.logica.tracking.PosicionAuditada;
import uy.carga.tse.logica.tracking.PosicionTracking;

/**
 * Recorrido real de cada guia en PostGIS ({@code posiciones_recorrido}) y
 * distancia de cada posicion a la ruta esperada ({@code rutas_guia}). SQL
 * nativo porque usa funciones de PostGIS que HQL no expresa. Las distancias
 * son ST_Distance sobre geography: metros sobre el esferoide.
 * <p>
 * Las posiciones se pasan como un solo parametro: un MULTIPOINT M en EWKT
 * cuya coordenada M es el instante en milisegundos desde epoch, que ST_Dump
 * vuelve a separar en filas. Asi no hace falta un insert por posicion ni
 * pasar arrays como parametro.
 */
@Stateless
public class RecorridosGuia {

    private static final String POSICIONES =
        "ST_Dump(ST_GeomFromEWKT(:posiciones))";

    @PersistenceContext
    EntityManager em;

    /**
     * Reemplaza el recorrido guardado de la guia. Dos posiciones con el mismo
     * instante se guardan una sola vez.
     */
    public void reemplazar(UUID guiaId, List<PosicionTracking> posiciones) {
        em.createNativeQuery(
            "delete from posiciones_recorrido where guia_id = :guiaId"
        )
            .setParameter("guiaId", guiaId)
            .executeUpdate();
        if (posiciones.isEmpty()) {
            return;
        }
        em.createNativeQuery(
            "insert into posiciones_recorrido" +
                " (guia_id, timestamp, ubicacion)" +
                " select :guiaId, to_timestamp(ST_M(d.geom) / 1000)," +
                " cast(ST_Force2D(d.geom) as geography)" +
                " from " +
                POSICIONES +
                " d" +
                " on conflict do nothing"
        )
            .setParameter("guiaId", guiaId)
            .setParameter("posiciones", multipunto(posiciones))
            .executeUpdate();
    }

    /** Recorrido guardado de la guia, en orden; vacio si no tiene. */
    public List<PosicionAuditada> almacenadas(UUID guiaId) {
        return filas(
            em
                .createNativeQuery(
                    "select cast(round(extract(epoch from p.timestamp)" +
                        " * 1000) as bigint)," +
                        " ST_X(cast(p.ubicacion as geometry))," +
                        " ST_Y(cast(p.ubicacion as geometry))," +
                        " ST_Distance(p.ubicacion, r.trazado)" +
                        " from posiciones_recorrido p" +
                        " left join rutas_guia r on r.guia_id = p.guia_id" +
                        " where p.guia_id = :guiaId" +
                        " order by p.timestamp"
                )
                .setParameter("guiaId", guiaId)
                .getResultList()
        );
    }

    /**
     * Distancia a la ruta esperada de la guia de posiciones que no estan
     * guardadas (viaje en curso), en el mismo orden.
     */
    public List<PosicionAuditada> medir(
        UUID guiaId,
        List<PosicionTracking> posiciones
    ) {
        if (posiciones.isEmpty()) {
            return List.of();
        }
        return filas(
            em
                .createNativeQuery(
                    "select cast(ST_M(d.geom) as bigint)," +
                        " ST_X(d.geom), ST_Y(d.geom)," +
                        " ST_Distance(" +
                        "cast(ST_Force2D(d.geom) as geography), r.trazado)" +
                        " from " +
                        POSICIONES +
                        " d" +
                        " left join rutas_guia r on r.guia_id = :guiaId" +
                        " order by d.path[1]"
                )
                .setParameter("guiaId", guiaId)
                .setParameter("posiciones", multipunto(posiciones))
                .getResultList()
        );
    }

    static String multipunto(List<PosicionTracking> posiciones) {
        return posiciones
            .stream()
            .map(
                p ->
                    p.longitud() +
                    " " +
                    p.latitud() +
                    " " +
                    p.timestamp().toEpochMilli()
            )
            .collect(Collectors.joining(",", "SRID=4326;MULTIPOINTM(", ")"));
    }

    private static List<PosicionAuditada> filas(List<?> resultado) {
        return resultado
            .stream()
            .map(fila -> {
                Object[] f = (Object[]) fila;
                return new PosicionAuditada(
                    new PosicionTracking(
                        Instant.ofEpochMilli(((Number) f[0]).longValue()),
                        ((Number) f[1]).doubleValue(),
                        ((Number) f[2]).doubleValue()
                    ),
                    f[3] == null ? null : ((Number) f[3]).doubleValue()
                );
            })
            .toList();
    }
}
