package uy.carga.tse.logica.tracking;

import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaTrackingDto;
import uy.carga.tse.datatypes.traza.InterceptorTraza;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.MatriculaNoIdentificada;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.guia.ViajeDelVehiculo;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.infraccion.ResultadoInfraccion;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

/**
 * CU "Auditar evento de tracking" (letra 3.4.5, DA010): una vez por dia
 * cruza los eventos de tracking contra las Guias y las habilitaciones de
 * los vehiculos, y genera las infracciones VIAJE_SIN_GUIA /
 * VEHICULO_SIN_HABILITACION_VIGENTE donde corresponda.
 *
 * <p>La ventana de cada corrida se delimita por el momento en que el evento
 * se guardo en Mongo (no por su timestamp propio), con un margen de
 * solapamiento hacia atras del checkpoint, para no perder eventos que
 * llegan tarde por perdida de conectividad del vehiculo.
 *
 * <p>Con varias instancias del nucleo (AC06), el checkpoint y el arriendo de
 * {@link EjecucionTareaRepositorio} (fila {@code AUDITORIA_TRACKING} en
 * {@code ejecuciones_tareas}) aseguran que cada corrida la procese una sola
 * instancia; ver {@link uy.carga.tse.logica.pesaje.AuditoriaPesaje}, que usa
 * el mismo mecanismo.
 *
 * <p>Si la matricula de un evento no corresponde a ningun Vehiculo
 * registrado, no se genera infraccion (no hay empresa a quien asociarla o
 * notificar): se registra en {@link MatriculaNoIdentificada} para revision
 * manual.
 *
 * <p>VIAJE_SIN_GUIA se genera si algun evento de tracking del dia no cae
 * dentro de un viaje en curso del vehiculo a la hora de su timestamp. Un
 * viaje puede durar mas de un dia, asi que no se compara contra
 * {@code Guia.fecha} (que es solo la fecha programada): se usan el
 * EventoInicio y el EventoFin reales y, si todavia esta EN_CURSO sin
 * EventoFin, se acota con el periodo maximo de viaje de la configuracion (el
 * mismo limite que aplica
 * {@link uy.carga.tse.logica.evento.FinalizacionViajes} para cerrarlo
 * automaticamente). Ver {@link GuiaRepositorio#viajesDelDia}.
 *
 * <p>Tambien se puede correr a mano ({@link #ejecutar}, POST
 * /tareas/auditoria-tracking). La exclusion la da solo el arriendo, por eso
 * la concurrencia es BEAN: con el lock WRITE por defecto, una llamada que
 * llega durante una corrida esperaria a que termine y despues correria otra
 * vez, en lugar de ignorarse.
 */
@Singleton
@Interceptors(InterceptorTraza.class)
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
public class AuditoriaTrackingJob implements AuditoriaTrackingJobLocal {

    static final String TAREA = "AUDITORIA_TRACKING";

    // Ventana de la primera corrida, cuando todavia no hay checkpoint
    static final Duration VENTANA_PRIMERA_CORRIDA = Duration.ofDays(1);

    // Hacia atras del checkpoint, para no perder eventos que llegan tarde
    static final Duration MARGEN_SOLAPAMIENTO = Duration.ofHours(6);

    // Si la instancia se cae a mitad de corrida, otra puede tomar la tarea
    // pasado este tiempo
    static final Duration ARRIENDO = Duration.ofMinutes(30);

    private static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    // Estados de Guia que representan un viaje real; el resto (INCOMPLETA,
    // PENDIENTE, NO_REALIZADA) se trata igual que "no tiene guia"
    private static final Set<EstadoGuia> GUIA_VALIDA = Set.of(
        EstadoGuia.EN_CURSO,
        EstadoGuia.FINALIZADA
    );

    private static final Logger log = LoggerFactory.getLogger(
        AuditoriaTrackingJob.class
    );

    @Inject
    EventosTrackingRepositorio eventosTrackingRepositorio;

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    MatriculaNoIdentificadaRepositorio matriculaNoIdentificadaRepositorio;

    @Inject
    InfraccionServicioLocal infraccionServicio;

    @Inject
    EjecucionTareaRepositorio ejecucionRepositorio;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    Clock reloj = Clock.systemUTC();

    /**
     * Resumen de una corrida.
     *
     * @param desde                     inicio de la ventana auditada
     * @param hasta                     fin de la ventana, exclusive
     * @param matriculasConActividad    matriculas con eventos en la ventana
     * @param viajesSinGuia             VIAJE_SIN_GUIA nuevas
     * @param sinHabilitacionVigente    VEHICULO_SIN_HABILITACION_VIGENTE
     *                                  nuevas
     * @param matriculasNoIdentificadas matriculas sin vehiculo vistas por
     *                                  primera vez
     */
    public record Resultado(
        Instant desde,
        Instant hasta,
        int matriculasConActividad,
        int viajesSinGuia,
        int sinHabilitacionVigente,
        int matriculasNoIdentificadas
    ) {}

    // No persistente: si el servidor estaba caido a esa hora, se audita en
    // la corrida siguiente (el margen de solapamiento cubre lo que haya
    // quedado pendiente). Sin transaccion propia: cada matricula se procesa
    // en la suya (InfraccionServicio y los repositorios ya son
    // transaccionales), para que un error en una no deshaga lo ya procesado
    // de las demas. Nunca deja escapar una excepcion, para que el
    // contenedor no reintente la corrida fuera de programa
    @Schedule(hour = "2", timezone = "America/Montevideo", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void programado() {
        try {
            auditar();
        } catch (RuntimeException e) {
            log.warn(
                "Auditoria de tracking abortada, se reintenta en la proxima" +
                    " corrida: {}",
                e.getMessage(),
                e
            );
        }
    }

    // Sin transaccion propia, igual que la corrida programada: si no, el
    // arriendo no se veria desde otras instancias hasta el final
    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public ResultadoAuditoriaTrackingDto ejecutar() {
        Resultado r = auditar().orElseThrow(() ->
            new ConflictoException(
                CodigoError.TAREA_EN_EJECUCION,
                "La auditoria de tracking ya se esta ejecutando"
            )
        );
        return new ResultadoAuditoriaTrackingDto(
            r.desde(),
            r.hasta(),
            r.matriculasConActividad(),
            r.viajesSinGuia(),
            r.sinHabilitacionVigente(),
            r.matriculasNoIdentificadas()
        );
    }

    /**
     * Corre una auditoria si ninguna otra instancia la esta corriendo.
     *
     * @return el resumen; vacio si otra corrida tiene la tarea
     */
    Optional<Resultado> auditar() {
        Instant inicio = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        // Milisegundos: es el testigo para liberar el arriendo y tiene que
        // volver igual de la base
        Instant arriendo = inicio.plus(ARRIENDO).truncatedTo(ChronoUnit.MILLIS);
        if (ejecucionRepositorio.tomar(TAREA, inicio, arriendo) == 0) {
            if (ejecucionRepositorio.porNombre(TAREA).isEmpty()) {
                log.error(
                    "Falta la fila {} en ejecuciones_tareas (migracion V18)",
                    TAREA
                );
            } else {
                log.debug(
                    "Auditoria de tracking: la esta corriendo otra instancia"
                );
            }
            return Optional.empty();
        }

        boolean completa = false;
        try {
            Resultado resultado = auditarDesde(inicio, ultimaEjecucion());
            completa = true;
            return Optional.of(resultado);
        } finally {
            if (completa) {
                ejecucionRepositorio.finalizar(TAREA, inicio, arriendo);
            } else {
                ejecucionRepositorio.liberar(TAREA, arriendo);
            }
        }
    }

    private Instant ultimaEjecucion() {
        return ejecucionRepositorio
            .porNombre(TAREA)
            .map(EjecucionTarea::getUltimaEjecucion)
            .orElse(null);
    }

    private Resultado auditarDesde(Instant inicio, Instant ultimaEjecucion) {
        Instant desde =
            ultimaEjecucion == null
                ? inicio.minus(VENTANA_PRIMERA_CORRIDA)
                : ultimaEjecucion.minus(MARGEN_SOLAPAMIENTO);
        Instant hasta = inicio;
        log.info(
            "Auditoria de tracking: iniciando corrida [{}, {})",
            desde,
            hasta
        );

        List<MatriculaConActividad> actividad =
            eventosTrackingRepositorio.porMatricula(desde, hasta);
        Duration periodoMaximoViaje = configuracionRepositorio
            .actual()
            .map(ConfiguracionSistema::getPeriodoMaximoViaje)
            .orElse(null);
        if (periodoMaximoViaje == null) {
            log.warn(
                "Sin configuracion: la auditoria de tracking no puede acotar" +
                    " los viajes en curso que todavia no registraron el fin"
            );
        }

        int viajesSinGuia = 0;
        int sinHabilitacion = 0;
        int noIdentificadas = 0;
        for (MatriculaConActividad item : actividad) {
            try {
                Optional<Vehiculo> vehiculo = vehiculoRepositorio.porMatricula(
                    item.matricula()
                );
                if (vehiculo.isEmpty()) {
                    if (registrarNoIdentificada(item)) {
                        noIdentificadas++;
                    }
                    continue;
                }
                for (LocalDate fecha : item.fechas()) {
                    TipoInfraccion generada = auditarFecha(
                        vehiculo.get(),
                        fecha,
                        item.cantidadEventos(),
                        periodoMaximoViaje
                    );
                    if (generada == TipoInfraccion.VIAJE_SIN_GUIA) {
                        viajesSinGuia++;
                    } else if (
                        generada ==
                        TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE
                    ) {
                        sinHabilitacion++;
                    }
                }
            } catch (RuntimeException e) {
                log.warn(
                    "No se pudo auditar la matricula {}",
                    item.matricula(),
                    e
                );
            }
        }

        // Sin novedades (nada nuevo generado) solo queda rastro en debug: una
        // corrida que vuelve a ver la misma actividad que la anterior (viajes
        // en curso, matriculas ya conocidas) no es informacion nueva
        if (viajesSinGuia > 0 || sinHabilitacion > 0 || noIdentificadas > 0) {
            log.info(
                "Auditoria de tracking [{}, {}): {} matricula(s) con actividad," +
                    " {} viaje(s) sin guia nuevo(s), {} sin habilitacion vigente nueva(s)," +
                    " {} matricula(s) no identificada(s) por primera vez",
                desde,
                hasta,
                actividad.size(),
                viajesSinGuia,
                sinHabilitacion,
                noIdentificadas
            );
        } else {
            log.debug(
                "Auditoria de tracking [{}, {}): {} matricula(s) con actividad, sin novedades",
                desde,
                hasta,
                actividad.size()
            );
        }
        return new Resultado(
            desde,
            hasta,
            actividad.size(),
            viajesSinGuia,
            sinHabilitacion,
            noIdentificadas
        );
    }

    /** @return true si la matricula no se conocia de antes */
    private boolean registrarNoIdentificada(MatriculaConActividad item) {
        Instant ahora = Instant.now();
        Optional<MatriculaNoIdentificada> existente =
            matriculaNoIdentificadaRepositorio.porMatricula(item.matricula());
        MatriculaNoIdentificada registro = existente.orElseGet(() -> {
            MatriculaNoIdentificada nueva = new MatriculaNoIdentificada();
            nueva.setMatricula(item.matricula());
            nueva.setPrimeraVezVista(ahora);
            nueva.setCantidadEventos(0);
            return nueva;
        });
        registro.setUltimaVezVista(ahora);
        registro.setCantidadEventos(
            registro.getCantidadEventos() + item.cantidadEventos()
        );
        if (existente.isEmpty()) {
            matriculaNoIdentificadaRepositorio.insert(registro);
        } else {
            matriculaNoIdentificadaRepositorio.update(registro);
        }
        return existente.isEmpty();
    }

    /**
     * @return el tipo de infraccion si se registro una nueva, o null si no
     *     se encontro ninguna condicion de infraccion o si el hecho ya
     *     estaba registrado de una corrida anterior
     */
    private TipoInfraccion auditarFecha(
        Vehiculo vehiculo,
        LocalDate fecha,
        long cantidadEventos,
        Duration periodoMaximoViaje
    ) {
        Instant inicioDia = fecha.atStartOfDay(ZONA).toInstant();
        Instant finDia = fecha.plusDays(1).atStartOfDay(ZONA).toInstant();
        // Sin configuracion, no hay como acotar un viaje en curso sin fin:
        // se lo trata como si pudiera cubrir cualquier dia (el mismo
        // comportamiento que antes de este chequeo)
        Instant cotaMinimaSiEnCurso =
            periodoMaximoViaje == null
                ? Instant.EPOCH
                : inicioDia.minus(periodoMaximoViaje);

        List<ViajeDelVehiculo> viajes = guiaRepositorio.viajesDelDia(
            vehiculo.getId(),
            GUIA_VALIDA,
            inicioDia,
            finDia,
            cotaMinimaSiEnCurso
        );
        // Mongo guarda milisegundos: el ultimo instante del dia
        List<PosicionTracking> posiciones =
            eventosTrackingRepositorio.posiciones(
                vehiculo.getMatricula(),
                inicioDia,
                finDia.minusMillis(1)
            );
        // Lo que importa es si habia un viaje en curso a la hora de cada
        // evento, no si hubo un viaje en algun momento del dia
        List<PosicionTracking> sinViaje = posiciones
            .stream()
            .filter(posicion ->
                viajes
                    .stream()
                    .noneMatch(viaje ->
                        viaje.contiene(posicion.timestamp(), periodoMaximoViaje)
                    )
            )
            .toList();

        if (viajes.isEmpty() || !sinViaje.isEmpty()) {
            Map<String, Object> evidencia = new LinkedHashMap<>();
            evidencia.put("matricula", vehiculo.getMatricula());
            evidencia.put("fecha", fecha.toString());
            evidencia.put("cantidadEventosTracking", cantidadEventos);
            evidencia.put("eventosTracking", aEvidencia(vehiculo, sinViaje));
            ResultadoInfraccion resultado = infraccionServicio.registrar(
                new NuevaInfraccion(
                    TipoInfraccion.VIAJE_SIN_GUIA,
                    null,
                    vehiculo.getId(),
                    NuevaInfraccion.clave(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        vehiculo.getMatricula(),
                        fecha
                    ),
                    evidencia
                )
            );
            return resultado.nueva() ? TipoInfraccion.VIAJE_SIN_GUIA : null;
        }

        ViajeDelVehiculo viaje = viajes.get(0);
        LocalDate vencimientoPnc =
            vehiculo.getPermisoNacionalDeCirculacion() == null
                ? null
                : vehiculo
                      .getPermisoNacionalDeCirculacion()
                      .getFechaVencimiento();
        LocalDate vencimientoItv =
            vehiculo.getInspeccionTecnicaVehicular() == null
                ? null
                : vehiculo
                      .getInspeccionTecnicaVehicular()
                      .getFechaVencimiento();
        boolean pncVencido =
            vencimientoPnc == null || vencimientoPnc.isBefore(fecha);
        boolean itvVencida =
            vencimientoItv == null || vencimientoItv.isBefore(fecha);

        if (!pncVencido && !itvVencida) {
            return null;
        }

        // Las dos fechas de vencimiento, esten vencidas o no; null si el
        // vehiculo no tiene el permiso cargado. Las posiciones son las del
        // dia auditado, no las de todo el viaje de la guia
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("matricula", vehiculo.getMatricula());
        evidencia.put("fecha", fecha.toString());
        evidencia.put(
            "vencimientoPermisoNacionalDeCirculacion",
            texto(vencimientoPnc)
        );
        evidencia.put("permisoNacionalDeCirculacionVigente", !pncVencido);
        evidencia.put(
            "vencimientoInspeccionTecnicaVehicular",
            texto(vencimientoItv)
        );
        evidencia.put("inspeccionTecnicaVehicularVigente", !itvVencida);
        evidencia.put("cantidadEventosTracking", cantidadEventos);
        evidencia.put("eventosTracking", aEvidencia(vehiculo, posiciones));
        ResultadoInfraccion resultado = infraccionServicio.registrar(
            new NuevaInfraccion(
                TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
                null,
                vehiculo.getId(),
                NuevaInfraccion.clave(
                    TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
                    viaje.guiaId()
                ),
                evidencia
            )
        );
        return resultado.nueva()
            ? TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE
            : null;
    }

    private static List<Map<String, Object>> aEvidencia(
        Vehiculo vehiculo,
        List<PosicionTracking> posiciones
    ) {
        return posiciones
            .stream()
            .map(posicion -> posicion.aEvidencia(vehiculo.getMatricula()))
            .toList();
    }

    private static String texto(LocalDate fecha) {
        return fecha == null ? null : fecha.toString();
    }
}
