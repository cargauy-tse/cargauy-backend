package uy.carga.tse.logica.mensajeria;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.data.Limit;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.Timeout;
import jakarta.ejb.TimerConfig;
import jakarta.ejb.TimerService;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.traza.InterceptorTraza;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.MensajeSaliente;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;

/**
 * Publica en Kafka los mensajes de la outbox ({@link ColaMensajes}) y los
 * borra una vez que el broker los confirmo.
 * <p>
 * Entrega at-least-once: si la instancia se cae entre publicar y borrar, el
 * mensaje se vuelve a publicar en la corrida siguiente, asi que los
 * consumidores tienen que ser idempotentes.
 * <p>
 * Si Kafka no responde, la corrida se corta en ese mensaje y los pendientes
 * quedan para la siguiente, en el mismo orden (como la auditoria de pesajes
 * con el Sistema de Balanzas). Con varias instancias del nucleo (AC06), el
 * arriendo de {@link EjecucionTareaRepositorio} (fila
 * {@code PUBLICACION_MENSAJES}) hace que publique una sola a la vez.
 * <p>
 * Cada mensaje sale con la traza de la operacion que lo encolo en el header
 * {@code traceparent}.
 */
@Singleton
@Startup
@Interceptors(InterceptorTraza.class)
public class PublicadorMensajes {

    static final String TAREA = "PUBLICACION_MENSAJES";

    // Mensajes por consulta a la base
    static final int LOTE = 100;

    // Si la instancia se cae a mitad de corrida, otra puede tomar la tarea
    // pasado este tiempo
    static final Duration ARRIENDO = Duration.ofMinutes(5);

    // Cuanto se espera la confirmacion del broker por cada mensaje
    static final Duration ESPERA_CONFIRMACION = Duration.ofSeconds(20);

    static final Duration DEMORA_INICIAL = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(
        PublicadorMensajes.class
    );

    @Inject
    MensajeSalienteRepositorio mensajeRepositorio;

    @Inject
    EjecucionTareaRepositorio ejecucionRepositorio;

    @Resource
    TimerService timerService;

    Clock reloj = Clock.systemUTC();

    Producer<String, String> productor;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        KafkaConfig config = KafkaConfig.fromLookup(entorno);
        if (!config.configurado()) {
            log.info(
                "Publicacion de mensajes desactivada: falta" +
                    " KAFKA_BOOTSTRAP_SERVERS; quedan en la outbox"
            );
            return;
        }
        // Los serializers se pasan como instancias y no por nombre de clase:
        // Kafka los buscaria con un classloader que no ve el EAR
        productor = new KafkaProducer<>(
            propiedades(config.servidores()),
            new StringSerializer(),
            new StringSerializer()
        );
        // No persistente: cada instancia la programa al arrancar y el
        // arriendo evita que corran dos a la vez
        timerService.createIntervalTimer(
            DEMORA_INICIAL.toMillis(),
            config.intervaloPublicacion().toMillis(),
            new TimerConfig(TAREA, false)
        );
        log.info(
            "Publicacion de mensajes en {} cada {} segundos",
            config.servidores(),
            config.intervaloPublicacion().toSeconds()
        );
    }

    static Properties propiedades(String servidores) {
        Properties propiedades = new Properties();
        propiedades.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, servidores);
        // Confirmado por el broker y sin duplicados por los reintentos del
        // propio productor
        propiedades.put(ProducerConfig.ACKS_CONFIG, "all");
        propiedades.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        // Que un broker caido corte la corrida rapido en vez de colgarla: lo
        // pendiente queda en la outbox para la siguiente
        propiedades.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 10_000);
        propiedades.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 10_000);
        propiedades.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000);
        return propiedades;
    }

    @PreDestroy
    void detener() {
        if (productor != null) {
            productor.close(Duration.ofSeconds(5));
        }
    }

    // Sin transaccion propia: cada borrado va en la suya, asi lo ya
    // publicado no se vuelve a publicar si falla un mensaje posterior. Nunca
    // deja escapar una excepcion, para que el contenedor no reintente la
    // corrida fuera de programa
    @Timeout
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void alVencer() {
        try {
            publicar();
        } catch (RuntimeException e) {
            log.warn(
                "Publicacion de mensajes abortada, se reintenta en la" +
                    " proxima corrida: {}",
                e.getMessage(),
                e
            );
        }
    }

    /**
     * Publica los pendientes si ninguna otra instancia lo esta haciendo.
     *
     * @return cuantos se publicaron; -1 si otra instancia tiene la tarea
     */
    int publicar() {
        Instant inicio = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        // Milisegundos: es el testigo para liberar el arriendo y tiene que
        // volver igual de la base
        Instant arriendo = inicio.plus(ARRIENDO).truncatedTo(ChronoUnit.MILLIS);
        if (ejecucionRepositorio.tomar(TAREA, inicio, arriendo) == 0) {
            if (ejecucionRepositorio.porNombre(TAREA).isEmpty()) {
                log.error(
                    "Falta la fila {} en ejecuciones_tareas (migracion V25)",
                    TAREA
                );
            }
            return -1;
        }

        boolean completa = false;
        int publicados = 0;
        try {
            List<MensajeSaliente> lote;
            do {
                lote = mensajeRepositorio.pendientes(Limit.of(LOTE));
                for (MensajeSaliente mensaje : lote) {
                    if (!enviar(mensaje)) {
                        return publicados;
                    }
                    mensajeRepositorio.delete(mensaje);
                    publicados++;
                }
            } while (lote.size() == LOTE);
            completa = true;
            if (publicados > 0) {
                log.debug("Se publicaron {} mensajes", publicados);
            }
            return publicados;
        } finally {
            if (completa) {
                ejecucionRepositorio.finalizar(TAREA, inicio, arriendo);
            } else {
                ejecucionRepositorio.liberar(TAREA, arriendo);
            }
        }
    }

    /** @return true si el broker confirmo el mensaje */
    private boolean enviar(MensajeSaliente mensaje) {
        ProducerRecord<String, String> registro = new ProducerRecord<>(
            mensaje.getTopico(),
            mensaje.getClave(),
            mensaje.getValor()
        );
        if (mensaje.getTraceparent() != null) {
            registro
                .headers()
                .add(
                    Traza.HEADER,
                    mensaje.getTraceparent().getBytes(StandardCharsets.UTF_8)
                );
        }
        // Lo que se loguee sobre el mensaje va con la traza que lo origino
        try (Traza.Ambito _ = Traza.continuar(mensaje.getTraceparent())) {
            return enviar(mensaje, registro);
        }
    }

    private boolean enviar(
        MensajeSaliente mensaje,
        ProducerRecord<String, String> registro
    ) {
        try {
            productor
                .send(registro)
                .get(ESPERA_CONFIRMACION.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            log.warn(
                "No se pudo publicar el mensaje {} en {}; se reintenta en la" +
                    " proxima corrida: {}",
                mensaje.getId(),
                mensaje.getTopico(),
                e.getMessage()
            );
            return false;
        }
    }
}
