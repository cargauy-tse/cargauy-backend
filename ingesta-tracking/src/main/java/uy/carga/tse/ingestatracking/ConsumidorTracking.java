package uy.carga.tse.ingestatracking;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.enterprise.concurrent.ManagedExecutors;
import jakarta.enterprise.concurrent.ManagedTask;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;
import uy.carga.tse.datatypes.traza.Traza;

/**
 * Consume los eventos del topic de tracking y los guarda en Mongo.
 *
 * <p>Todas las instancias de la ingesta usan el mismo grupo de consumidores,
 * asi que Kafka les reparte las particiones: con tantas instancias como
 * particiones, cada una consume una. Si una se cae, sus particiones pasan a
 * las demas.
 *
 * <p>El offset se confirma recien despues de guardar el lote. Si la instancia
 * se cae en el medio, el lote se vuelve a leer y los repetidos se descartan
 * por el id (ver {@link EventoTracking#id()}).
 */
@Singleton
@Startup
public class ConsumidorTracking {

    static final String TOPIC_POR_DEFECTO = "tracking-eventos";
    static final String GRUPO_POR_DEFECTO = "ingesta-tracking";
    static final String COLECCION = "eventos_tracking";
    static final Duration ESPERA_POLL = Duration.ofSeconds(1);
    static final Duration ESPERA_REINTENTO = Duration.ofSeconds(5);
    static final Duration ESPERA_CIERRE = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(
        ConsumidorTracking.class
    );

    @Resource
    ManagedExecutorService executor;

    Consumer<String, String> consumidor;
    AlmacenEventos almacen;
    String topic;
    Duration esperaReintento = ESPERA_REINTENTO;
    // La publica en Mongo PublicadorMetricas
    final Medicion medicion = new Medicion();

    private MongoClient mongo;
    private Future<?> tarea;
    // volatile: lo cambia detener() y lo lee el hilo del loop
    private volatile boolean activo = true;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
        // PostConstruct es sincronico, hasta que no hace return
        // no hace deploy el war, entonces se usa un executor
        tarea = executor.submit(
            ManagedExecutors.managedTask(
                () -> consumir(),
                Map.of(ManagedTask.LONGRUNNING_HINT, "true"),
                null
            )
        );
    }

    void iniciar(Function<String, String> entorno) {
        String mongoUri = requerida(entorno, "MONGO_URI");
        String servidores = requerida(entorno, "KAFKA_BOOTSTRAP_SERVERS");
        String usuario = requerida(entorno, "KAFKA_SASL_USER");
        String contrasena = requerida(entorno, "KAFKA_SASL_PASSWORD");
        String certificadoCA = requerida(entorno, "KAFKA_SSL_CA_LOCATION");
        topic = opcional(entorno, "KAFKA_TOPIC", TOPIC_POR_DEFECTO);
        String grupo = opcional(entorno, "KAFKA_GROUP_ID", GRUPO_POR_DEFECTO);

        ConnectionString conexion = new ConnectionString(mongoUri);
        if (conexion.getDatabase() == null) {
            throw new IllegalStateException(
                "MONGO_URI no indica la base de datos"
            );
        }
        mongo = MongoClients.create(conexion);
        almacen = new AlmacenEventos(
            mongo.getDatabase(conexion.getDatabase()).getCollection(COLECCION)
        );
        try {
            almacen.crearIndices();
        } catch (RuntimeException e) {
            // No impide consumir: solo hace mas lenta la consulta de
            // actividad de los nodos. Se reintenta en el proximo despliegue
            log.warn(
                "No se pudo crear el indice de proveedor en {}: {}",
                COLECCION,
                e.getMessage()
            );
        }

        // Los deserializers se pasan como instancias y no por nombre de
        // clase: Kafka los buscaria con un classloader que no ve el WAR
        consumidor = new KafkaConsumer<>(
            propiedades(servidores, grupo, usuario, contrasena, certificadoCA),
            new StringDeserializer(),
            new StringDeserializer()
        );
        log.info(
            "Consumidor de tracking configurado: topic {}, grupo {}",
            topic,
            grupo
        );
    }

    static Properties propiedades(
        String servidores,
        String grupo,
        String usuario,
        String contrasena,
        String certificadoCA
    ) {
        Properties propiedades = new Properties();
        propiedades.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, servidores);
        propiedades.put(ConsumerConfig.GROUP_ID_CONFIG, grupo);
        // El offset se confirma a mano, despues de guardar en Mongo
        propiedades.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        // Un grupo sin offsets confirmados arranca desde lo mas viejo que
        // retiene el topic, y no solo desde lo que llegue despues
        propiedades.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // Listener INGESTA del broker: TLS + SCRAM con un usuario de solo
        // lectura, distinto del que usa sistema-tracking para escribir
        propiedades.put(
            CommonClientConfigs.SECURITY_PROTOCOL_CONFIG,
            "SASL_SSL"
        );
        propiedades.put(SaslConfigs.SASL_MECHANISM, "SCRAM-SHA-512");
        propiedades.put(
            SaslConfigs.SASL_JAAS_CONFIG,
            "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"" +
                escaparJaas(usuario) +
                "\" password=\"" +
                escaparJaas(contrasena) +
                "\";"
        );
        // El cliente soporta el certificado en PEM directo desde la 4.3.1,
        // sin convertirlo a un keystore Java como hace el broker
        propiedades.put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PEM");
        propiedades.put(
            SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG,
            certificadoCA
        );
        return propiedades;
    }

    /**
     * Escapa un valor para ponerlo entre comillas en la configuracion JAAS:
     * primero la barra, para no escapar dos veces la de las comillas.
     */
    static String escaparJaas(String valor) {
        return valor.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Loop del hilo de fondo: corre hasta que {@link #detener()} lo corta. */
    void consumir() {
        try {
            consumidor.subscribe(List.of(topic));
            while (activo) {
                try {
                    procesarLote();
                } catch (RuntimeException e) {
                    log.error(
                        "Error consumiendo eventos de tracking; se reintenta en {}",
                        esperaReintento,
                        e
                    );
                    esperar(esperaReintento);
                }
            }
        } finally {
            consumidor.close();
            log.info("Consumidor de tracking detenido");
        }
    }

    /**
     * Lee un lote, lo guarda y confirma el offset. Si no se puede guardar, lo
     * deja sin confirmar y vuelve a apuntar al principio del lote para
     * leerlo de nuevo.
     */
    void procesarLote() {
        ConsumerRecords<String, String> registros = consumidor.poll(
            ESPERA_POLL
        );
        medicion.lag(lag());
        if (registros.isEmpty()) {
            return;
        }
        // El lote es una operacion propia; cada evento ademas se valida con
        // la traza con la que lo publico el nodo
        try (Traza.Ambito _ = Traza.iniciar()) {
            guardarLote(registros);
        }
    }

    private void guardarLote(ConsumerRecords<String, String> registros) {
        long inicio = System.nanoTime();
        try {
            List<EventoTracking> eventos = eventos(registros);
            int insertados = almacen.guardar(eventos);
            consumidor.commitSync();
            medir(eventos, System.nanoTime() - inicio);
            log.debug(
                "Lote de {} mensajes: {} eventos nuevos",
                registros.count(),
                insertados
            );
        } catch (RuntimeException e) {
            medicion.error(e);
            log.warn(
                "No se pudo guardar un lote de {} mensajes; se reintenta en {}",
                registros.count(),
                esperaReintento,
                e
            );
            rebobinar(registros);
            esperar(esperaReintento);
        }
    }

    /**
     * Lo que procesa esta instancia, desde que arranco. Lock READ: lo pide
     * PublicadorMetricas mientras el loop corre en otro hilo (el loop no pasa
     * por el proxy del EJB, asi que no toma el lock).
     */
    @Lock(LockType.READ)
    public MedicionDto foto() {
        return medicion.foto();
    }

    /**
     * Mensajes que faltan consumir en las particiones asignadas, segun lo
     * que el consumidor ya sabe del ultimo poll (no consulta al broker). Null
     * si no tiene particiones o no sabe el lag de alguna.
     */
    Long lag() {
        Set<TopicPartition> asignadas = consumidor.assignment();
        if (asignadas.isEmpty()) {
            return null;
        }
        long total = 0;
        for (TopicPartition particion : asignadas) {
            OptionalLong lag;
            try {
                lag = consumidor.currentLag(particion);
            } catch (RuntimeException e) {
                return null;
            }
            if (lag.isEmpty()) {
                return null;
            }
            total += lag.getAsLong();
        }
        return total;
    }

    private void medir(List<EventoTracking> eventos, long nanos) {
        medicion.procesados(eventos.size(), nanos);
        Instant ahora = Instant.now();
        for (EventoTracking evento : eventos) {
            medicion.demora(Duration.between(evento.timestamp(), ahora));
        }
    }

    private List<EventoTracking> eventos(
        ConsumerRecords<String, String> registros
    ) {
        List<EventoTracking> eventos = new ArrayList<>();
        for (ConsumerRecord<String, String> registro : registros) {
            try (Traza.Ambito _ = Traza.continuar(traceparent(registro))) {
                try {
                    eventos.add(EventoTracking.desdeJson(registro.value()));
                } catch (EventoInvalidoException e) {
                    medicion.descartado(e.getClass().getSimpleName());
                    log.warn(
                        "Se descarta el mensaje {}-{} (clave {}): {}",
                        registro.partition(),
                        registro.offset(),
                        registro.key(),
                        e.getMessage()
                    );
                }
            }
        }
        return eventos;
    }

    /** El header traceparent del mensaje, o null si no lo trae. */
    static String traceparent(ConsumerRecord<String, String> registro) {
        Header header = registro.headers().lastHeader(Traza.HEADER);
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private void rebobinar(ConsumerRecords<String, String> registros) {
        // Si hubo un rebalanceo, las particiones que ya no son nuestras las
        // retoma otra instancia desde su ultimo offset confirmado
        for (TopicPartition particion : registros.partitions()) {
            if (consumidor.assignment().contains(particion)) {
                consumidor.seek(
                    particion,
                    registros.records(particion).getFirst().offset()
                );
            }
        }
    }

    private void esperar(Duration espera) {
        try {
            Thread.sleep(espera);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            activo = false;
        }
    }

    @PreDestroy
    void detener() {
        // El loop lo ve al terminar el poll() o la espera en curso, cierra el
        // consumidor y termina; recien ahi se puede cerrar Mongo
        activo = false;
        if (tarea != null) {
            try {
                tarea.get(ESPERA_CIERRE.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException e) {
                log.warn("El consumidor de tracking no se cerro bien", e);
            }
        }
        if (mongo != null) {
            mongo.close();
        }
    }

    private static String requerida(
        Function<String, String> entorno,
        String variable
    ) {
        String valor = entorno.apply(variable);
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException(variable + " no esta definida");
        }
        return valor;
    }

    private static String opcional(
        Function<String, String> entorno,
        String variable,
        String porDefecto
    ) {
        String valor = entorno.apply(variable);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}
