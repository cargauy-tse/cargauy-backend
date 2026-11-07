package uy.carga.tse.logica.nodo;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.Timeout;
import jakarta.ejb.TimerConfig;
import jakarta.ejb.TimerService;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.traza.InterceptorTraza;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;

/**
 * Consulta periodicamente el estado de los nodos perifericos (tracking y
 * balanzas) y lo guarda
 * (ENCENDIDO, APAGADO o SIN_RESPUESTA), para la pagina de nodos del
 * backoffice.
 * <p>
 * El intervalo lo edita el administrador sin redesplegar
 * ({@code ConfiguracionSistema.intervaloChequeoNodos}): en vez de
 * reprogramar el timer, este corre cada {@link #TICK} y en cada corrida
 * consulta solo los nodos cuyo ultimo chequeo es mas viejo que el intervalo.
 * Un cambio de intervalo aplica en la corrida siguiente. Con varias
 * instancias del nucleo (AC06), el arriendo de
 * {@link EjecucionTareaRepositorio} (fila {@code MONITOR_NODOS_PERIFERICOS})
 * hace que chequee una sola a la vez.
 */
@Singleton
@Interceptors(InterceptorTraza.class)
@Startup
public class MonitorNodosPerifericos {

    static final String TAREA = "MONITOR_NODOS_PERIFERICOS";

    // Es tambien el minimo del intervalo configurable
    static final Duration TICK = Duration.ofSeconds(10);

    // Si la instancia se cae a mitad de corrida, otra puede tomar la tarea
    // pasado este tiempo
    static final Duration ARRIENDO = Duration.ofMinutes(2);

    static final Duration DEMORA_INICIAL = Duration.ofSeconds(15);

    private static final Logger log = LoggerFactory.getLogger(
        MonitorNodosPerifericos.class
    );

    @Inject
    NodoPerifericoRepositorio nodoRepositorio;

    @Inject
    NodoPerifericoServicioLocal nodoServicio;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    EjecucionTareaRepositorio ejecucionRepositorio;

    @Resource
    TimerService timerService;

    Clock reloj = Clock.systemUTC();

    @PostConstruct
    void iniciar() {
        // No persistente: cada instancia lo programa al arrancar y el
        // arriendo evita que corran dos a la vez
        timerService.createIntervalTimer(
            DEMORA_INICIAL.toMillis(),
            TICK.toMillis(),
            new TimerConfig(TAREA, false)
        );
    }

    // Nunca deja escapar una excepcion, para que el contenedor no reintente
    // la corrida fuera de programa
    @Timeout
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void alVencer() {
        try {
            chequear();
        } catch (RuntimeException e) {
            log.warn(
                "Chequeo de nodos abortado, se reintenta en la proxima" +
                    " corrida: {}",
                e.getMessage(),
                e
            );
        }
    }

    /**
     * Consulta los nodos vencidos si ninguna otra instancia lo
     * esta haciendo. Un nodo que no responde no corta la corrida: queda
     * SIN_RESPUESTA (lo guarda el servicio) y se sigue con el siguiente.
     *
     * @return cuantos nodos se consultaron; -1 si otra instancia tiene la
     *         tarea
     */
    int chequear() {
        Instant inicio = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        // Milisegundos: es el testigo para liberar el arriendo y tiene que
        // volver igual de la base
        Instant arriendo = inicio.plus(ARRIENDO).truncatedTo(ChronoUnit.MILLIS);
        if (ejecucionRepositorio.tomar(TAREA, inicio, arriendo) == 0) {
            if (ejecucionRepositorio.porNombre(TAREA).isEmpty()) {
                log.error(
                    "Falta la fila {} en ejecuciones_tareas (migracion V29)",
                    TAREA
                );
            }
            return -1;
        }

        boolean completa = false;
        try {
            Duration intervalo = configuracionRepositorio
                .actual()
                .map(c -> c.getIntervaloChequeoNodos())
                .orElse(Duration.ofMinutes(1));
            List<UUID> vencidos = nodoRepositorio.vencidos(
                inicio.minus(intervalo)
            );
            for (UUID id : vencidos) {
                try {
                    nodoServicio.verificar(id);
                } catch (ExcepcionNegocio e) {
                    // SIN_RESPUESTA ya quedo guardado; el cambio de estado lo
                    // loguea el servicio, aca no se repite en cada corrida
                    log.debug("Nodo {}: {}", id, e.getMessage());
                } catch (RuntimeException e) {
                    log.warn(
                        "No se pudo chequear el nodo {}: {}",
                        id,
                        e.getMessage(),
                        e
                    );
                }
            }
            completa = true;
            return vencidos.size();
        } finally {
            if (completa) {
                ejecucionRepositorio.finalizar(TAREA, inicio, arriendo);
            } else {
                ejecucionRepositorio.liberar(TAREA, arriendo);
            }
        }
    }
}
