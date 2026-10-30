package uy.carga.tse.logica.dashboard;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltroDashboardParams;
import uy.carga.tse.datatypes.dashboard.FiltrosDashboardDto;
import uy.carga.tse.datatypes.dashboard.HabilitacionDto;
import uy.carga.tse.datatypes.dashboard.InfraccionesTipoDto;
import uy.carga.tse.datatypes.dashboard.ResumenInfraccionesDto;
import uy.carga.tse.datatypes.dashboard.ViajesPeriodoDto;
import uy.carga.tse.datatypes.dashboard.VolumenRubroDto;
import uy.carga.tse.datatypes.dashboard.ZonaDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.Fechas;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

/**
 * Dashboard de autoridades (CU 31 y 32): cantidad de empresas y vehiculos
 * habilitados, viajes por periodo, volumen de carga por rubro, infracciones
 * detectadas por tipo y tasa de confirmadas sobre detectadas. Las autoridades
 * ven los datos sin agregar por umbral (AC05 aplica solo a lo publico).
 */
@Stateless
public class DashboardServicio implements DashboardServicioLocal {

    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    /** Periodo por defecto: los ultimos 12 meses, contando el actual. */
    static final int MESES_POR_DEFECTO = 12;

    /** Largo maximo del periodo, para acotar el costo de las consultas. */
    static final int MAXIMO_ANIOS = 5;

    static final double RADIO_MAXIMO_KM = 1000;

    @Inject
    DashboardConsultas consultas;

    Clock reloj = Clock.systemUTC();

    @Override
    public DashboardDto obtener(FiltroDashboardParams params) {
        Instant ahora = Instant.now(reloj);
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        FiltroDashboard filtro = filtro(params, hoy);
        Granularidad granularidad = Granularidad.para(
            filtro.desde(),
            filtro.hasta()
        );

        List<ViajesPeriodoDto> serie = serie(
            filtro,
            granularidad,
            consultas.viajesPorPeriodo(filtro, granularidad)
        );
        long viajes = 0;
        BigDecimal peso = BigDecimal.ZERO;
        for (ViajesPeriodoDto punto : serie) {
            viajes += punto.viajes();
            peso = peso.add(punto.pesoKg());
        }

        List<InfraccionesTipoDto> porTipo = infraccionesPorTipo(
            consultas.infracciones(
                filtro,
                filtro.desde().atStartOfDay(ZONA).toInstant(),
                filtro.hasta().plusDays(1).atStartOfDay(ZONA).toInstant()
            )
        );

        return new DashboardDto(
            filtros(filtro),
            ahora,
            hoy,
            habilitacion(consultas.empresas(hoy)),
            habilitacion(consultas.vehiculos(hoy)),
            granularidad.name(),
            serie,
            viajes,
            peso,
            volumenPorRubro(consultas.volumenPorRubro(filtro)),
            porTipo,
            resumen(porTipo, filtro.filtraPorGuia())
        );
    }

    @Override
    public DashboardServicioLocal.ArchivoCsv exportarCsv(
        FiltroDashboardParams params
    ) {
        DashboardDto dashboard = obtener(params);
        String nombre =
            "dashboard_" +
            dashboard.filtros().desde() +
            "_" +
            dashboard.filtros().hasta() +
            ".csv";
        return new DashboardServicioLocal.ArchivoCsv(
            nombre,
            CsvDashboard.generar(dashboard)
        );
    }

    /** Valida los params y completa los valores por defecto. */
    static FiltroDashboard filtro(FiltroDashboardParams params, LocalDate hoy) {
        LocalDate hasta = vacio(params.getHasta())
            ? hoy
            : Fechas.parsear(params.getHasta());
        LocalDate desde = vacio(params.getDesde())
            ? YearMonth.from(hasta)
                  .minusMonths(MESES_POR_DEFECTO - 1)
                  .atDay(1)
            : Fechas.parsear(params.getDesde());
        if (desde.isAfter(hasta)) {
            throw new ValidacionNegocioException(
                CodigoError.RANGO_FECHAS_INVALIDO,
                "La fecha desde no puede ser posterior a la fecha hasta"
            );
        }
        if (desde.isBefore(hasta.minusYears(MAXIMO_ANIOS))) {
            throw new ValidacionNegocioException(
                CodigoError.RANGO_FECHAS_INVALIDO,
                "El periodo no puede ser de mas de " + MAXIMO_ANIOS + " anios"
            );
        }
        return new FiltroDashboard(
            desde,
            hasta,
            tiposCarga(params.getTipoCarga()),
            zona(
                "origen",
                params.getOrigenLatitud(),
                params.getOrigenLongitud(),
                params.getOrigenRadioKm()
            ),
            zona(
                "destino",
                params.getDestinoLatitud(),
                params.getDestinoLongitud(),
                params.getDestinoRadioKm()
            )
        );
    }

    private static Set<TipoCarga> tiposCarga(List<String> valores) {
        Set<TipoCarga> tipos = EnumSet.noneOf(TipoCarga.class);
        if (valores == null) {
            return tipos;
        }
        for (String valor : valores) {
            if (vacio(valor)) {
                continue;
            }
            try {
                tipos.add(
                    TipoCarga.valueOf(valor.trim().toUpperCase(Locale.ROOT))
                );
            } catch (IllegalArgumentException e) {
                throw new ValidacionNegocioException(
                    CodigoError.TIPO_CARGA_INVALIDO,
                    "Tipo de carga invalido: " + valor
                );
            }
        }
        // Todos los tipos es lo mismo que no filtrar
        return tipos.size() == TipoCarga.values().length
            ? EnumSet.noneOf(TipoCarga.class)
            : tipos;
    }

    /** Zona de origen o de destino; null si no vino ninguno de sus params. */
    private static FiltroDashboard.Zona zona(
        String cual,
        String textoLatitud,
        String textoLongitud,
        String textoRadio
    ) {
        boolean sinLatitud = vacio(textoLatitud);
        boolean sinLongitud = vacio(textoLongitud);
        boolean sinRadio = vacio(textoRadio);
        if (sinLatitud && sinLongitud && sinRadio) {
            return null;
        }
        if (sinLatitud || sinLongitud || sinRadio) {
            throw zonaInvalida(
                "La zona de " +
                    cual +
                    " necesita " +
                    cual +
                    "Latitud, " +
                    cual +
                    "Longitud y " +
                    cual +
                    "RadioKm"
            );
        }
        double latitud = numero(textoLatitud);
        double longitud = numero(textoLongitud);
        double radio = numero(textoRadio);
        if (
            latitud < -90 || latitud > 90 || longitud < -180 || longitud > 180
        ) {
            throw zonaInvalida(
                "Coordenadas fuera de rango en la zona de " + cual
            );
        }
        if (radio <= 0 || radio > RADIO_MAXIMO_KM) {
            throw zonaInvalida(
                "El radio tiene que ser mayor que 0 y de hasta " +
                    (int) RADIO_MAXIMO_KM +
                    " km"
            );
        }
        return new FiltroDashboard.Zona(latitud, longitud, radio);
    }

    private static double numero(String valor) {
        try {
            double numero = Double.parseDouble(valor.trim());
            if (Double.isFinite(numero)) {
                return numero;
            }
        } catch (NumberFormatException ignored) {
            // cae al error de abajo
        }
        throw zonaInvalida("Numero invalido en la zona: " + valor);
    }

    private static ValidacionNegocioException zonaInvalida(String mensaje) {
        return new ValidacionNegocioException(
            CodigoError.ZONA_INVALIDA,
            mensaje
        );
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }

    /** Un punto por intervalo del periodo, con 0 donde no hubo viajes. */
    static List<ViajesPeriodoDto> serie(
        FiltroDashboard filtro,
        Granularidad granularidad,
        List<FilaViajes> filas
    ) {
        Map<LocalDate, FilaViajes> porInicio = new HashMap<>();
        for (FilaViajes fila : filas) {
            porInicio.put(fila.inicio(), fila);
        }
        List<ViajesPeriodoDto> serie = new ArrayList<>();
        for (
            LocalDate inicio = granularidad.inicio(filtro.desde());
            !inicio.isAfter(filtro.hasta());
            inicio = granularidad.siguiente(inicio)
        ) {
            LocalDate fin = granularidad.siguiente(inicio).minusDays(1);
            FilaViajes fila = porInicio.get(inicio);
            serie.add(
                new ViajesPeriodoDto(
                    inicio.isBefore(filtro.desde()) ? filtro.desde() : inicio,
                    fin.isAfter(filtro.hasta()) ? filtro.hasta() : fin,
                    fila == null ? 0 : fila.viajes(),
                    fila == null ? BigDecimal.ZERO : fila.peso()
                )
            );
        }
        return serie;
    }

    private static List<VolumenRubroDto> volumenPorRubro(
        List<FilaRubro> filas
    ) {
        Map<Rubro, FilaRubro> porRubro = new EnumMap<>(Rubro.class);
        for (FilaRubro fila : filas) {
            porRubro.put(fila.rubro(), fila);
        }
        List<VolumenRubroDto> volumen = new ArrayList<>();
        for (Rubro rubro : Rubro.values()) {
            FilaRubro fila = porRubro.get(rubro);
            volumen.add(
                new VolumenRubroDto(
                    rubro.name(),
                    fila == null ? 0 : fila.viajes(),
                    fila == null ? BigDecimal.ZERO : fila.peso()
                )
            );
        }
        return volumen;
    }

    private static List<InfraccionesTipoDto> infraccionesPorTipo(
        List<FilaInfracciones> filas
    ) {
        Map<TipoInfraccion, Map<EstadoInfraccion, Long>> conteos =
            new EnumMap<>(TipoInfraccion.class);
        for (FilaInfracciones fila : filas) {
            conteos
                .computeIfAbsent(fila.tipo(), t ->
                    new EnumMap<>(EstadoInfraccion.class)
                )
                .merge(fila.estado(), fila.cantidad(), Long::sum);
        }
        List<InfraccionesTipoDto> porTipo = new ArrayList<>();
        for (TipoInfraccion tipo : TipoInfraccion.values()) {
            Map<EstadoInfraccion, Long> estados = conteos.getOrDefault(
                tipo,
                Map.of()
            );
            long detectadas = 0;
            for (long cantidad : estados.values()) {
                detectadas += cantidad;
            }
            long confirmadas = estados.getOrDefault(
                EstadoInfraccion.CONFIRMADA,
                0L
            );
            long desestimadas = estados.getOrDefault(
                EstadoInfraccion.DESESTIMADA,
                0L
            );
            porTipo.add(
                new InfraccionesTipoDto(
                    tipo.name(),
                    detectadas,
                    confirmadas,
                    desestimadas,
                    detectadas - confirmadas - desestimadas,
                    tasa(confirmadas, detectadas)
                )
            );
        }
        return porTipo;
    }

    private static ResumenInfraccionesDto resumen(
        List<InfraccionesTipoDto> porTipo,
        boolean soloConGuia
    ) {
        long detectadas = 0;
        long confirmadas = 0;
        long desestimadas = 0;
        long enProceso = 0;
        for (InfraccionesTipoDto tipo : porTipo) {
            detectadas += tipo.detectadas();
            confirmadas += tipo.confirmadas();
            desestimadas += tipo.desestimadas();
            enProceso += tipo.enProceso();
        }
        return new ResumenInfraccionesDto(
            detectadas,
            confirmadas,
            desestimadas,
            enProceso,
            tasa(confirmadas, detectadas),
            soloConGuia
        );
    }

    /** confirmadas / detectadas; null si no hay detectadas. */
    static Double tasa(long confirmadas, long detectadas) {
        return detectadas == 0 ? null : (double) confirmadas / detectadas;
    }

    private static HabilitacionDto habilitacion(ConteoHabilitacion conteo) {
        return new HabilitacionDto(conteo.registrados(), conteo.habilitados());
    }

    private static FiltrosDashboardDto filtros(FiltroDashboard filtro) {
        return new FiltrosDashboardDto(
            filtro.desde(),
            filtro.hasta(),
            filtro.tiposCarga().stream().map(TipoCarga::name).toList(),
            zonaDto(filtro.zonaOrigen()),
            zonaDto(filtro.zonaDestino())
        );
    }

    private static ZonaDto zonaDto(FiltroDashboard.Zona zona) {
        return zona == null
            ? null
            : new ZonaDto(zona.latitud(), zona.longitud(), zona.radioKm());
    }
}
