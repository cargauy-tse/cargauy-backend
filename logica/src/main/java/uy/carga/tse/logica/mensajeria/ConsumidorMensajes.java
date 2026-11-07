package uy.carga.tse.logica.mensajeria;

import jakarta.ejb.EJBException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;
import java.util.Properties;
import java.util.Set;
import java.util.function.BiConsumer;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.traza.Traza;

/**
 * Loop que consume un topico con un grupo de consumidores y le pasa cada
 * mensaje (clave y valor) a un procesador. No es un bean: lo crea y lo corre
 * en un hilo propio quien lo usa (ver viaje.ConsumidoresAuditoriaViaje).
 * <p>
 * Misma politica que ConsumidorTracking en ingesta-tracking:
 * <ul>
 *   <li>El offset se confirma recien despues de procesar todo el lote, asi
 *       que la entrega es at-least-once y el procesador tiene que ser
 *       idempotente.</li>
 *   <li>Si el procesador lanza {@link MensajeInvalidoException}, el mensaje
 *       se descarta con un warning: reintentarlo trancaria la particion para
 *       siempre.</li>
 *   <li>Cualquier otra excepcion (base, Sistema de Balanzas, ...) deja el
 *       lote sin confirmar, vuelve al principio del lote y lo reintenta
 *       despues de {@link KafkaConfig#esperaReintento()}. Los mensajes del
 *       lote que ya se habian procesado se procesan de nuevo.</li>
 * </ul>
 */
public class ConsumidorMensajes {

    static final Duration ESPERA_POLL = Duration.ofSeconds(1);

    // Cada mensaje puede consultar la base, Mongo y el Sistema de Balanzas:
    // lotes chicos para no pasarse de max.poll.interval.ms (5 minutos) y que
    // un reintento no repita mucho trabajo
    static final int MENSAJES_POR_LOTE = 20;

    private static final Logger log = LoggerFactory.getLogger(
        ConsumidorMensajes.class
    );

    final Consumer<String, String> consumidor;
    final String topico;
    final String grupo;
    final BiConsumer<String, String> procesador;
    final Duration esperaReintento;
    final Medicion medicion;

    // volatile: lo cambia detener() y lo lee el hilo del loop
    private volatile boolean activo = true;

    ConsumidorMensajes(
        Consumer<String, String> consumidor,
        String topico,
        String grupo,
        BiConsumer<String, String> procesador,
        Duration esperaReintento
    ) {
        this(
            consumidor,
            topico,
            grupo,
            procesador,
            esperaReintento,
            new Medicion()
        );
    }

    ConsumidorMensajes(
        Consumer<String, String> consumidor,
        String topico,
        String grupo,
        BiConsumer<String, String> procesador,
        Duration esperaReintento,
        Medicion medicion
    ) {
        this.consumidor = consumidor;
        this.topico = topico;
        this.grupo = grupo;
        this.procesador = procesador;
        this.esperaReintento = esperaReintento;
        this.medicion = medicion;
    }

    /**
     * @param procesador recibe la clave y el valor de cada mensaje
     * @param medicion donde se cuentan los mensajes procesados, descartados
     *     y fallidos, su latencia y el lag del grupo
     */
    public static ConsumidorMensajes crear(
        KafkaConfig config,
        String topico,
        String grupo,
        BiConsumer<String, String> procesador,
        Medicion medicion
    ) {
        // Los deserializers se pasan como instancias y no por nombre de
        // clase: Kafka los buscaria con un classloader que no ve el EAR
        return new ConsumidorMensajes(
            new KafkaConsumer<>(
                propiedades(config.servidores(), grupo),
                new StringDeserializer(),
                new StringDeserializer()
            ),
            topico,
            grupo,
            procesador,
            config.esperaReintento(),
            medicion
        );
    }

    static Properties propiedades(String servidores, String grupo) {
        Properties propiedades = new Properties();
        propiedades.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, servidores);
        propiedades.put(ConsumerConfig.GROUP_ID_CONFIG, grupo);
        // El offset se confirma a mano, despues de procesar el lote
        propiedades.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        // Un grupo nuevo procesa tambien lo que se publico antes de que
        // existiera, mientras el topico lo retenga
        propiedades.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        propiedades.put(
            ConsumerConfig.MAX_POLL_RECORDS_CONFIG,
            MENSAJES_POR_LOTE
        );
        return propiedades;
    }

    /** Corre hasta que {@link #detener()} lo corta. */
    public void consumir() {
        try {
            consumidor.subscribe(List.of(topico));
            log.info("Consumidor {} suscrito a {}", grupo, topico);
            while (activo) {
                try {
                    procesarLote();
                } catch (RuntimeException e) {
                    log.error(
                        "Error del consumidor {}; se reintenta en {}",
                        grupo,
                        esperaReintento,
                        e
                    );
                    esperar(esperaReintento);
                }
            }
        } finally {
            consumidor.close();
            log.info("Consumidor {} detenido", grupo);
        }
    }

    /** El loop termina al volver del poll o de la espera en curso. */
    public void detener() {
        activo = false;
    }

    /**
     * Lee un lote, lo procesa y confirma el offset. Si falla, lo deja sin
     * confirmar y vuelve al principio del lote para leerlo de nuevo.
     */
    void procesarLote() {
        ConsumerRecords<String, String> registros = consumidor.poll(
            ESPERA_POLL
        );
        medicion.lag(lag());
        if (registros.isEmpty()) {
            return;
        }
        // El mensaje en proceso, para loguear la falla con su traza
        ConsumerRecord<String, String> enProceso = null;
        try {
            for (ConsumerRecord<String, String> registro : registros) {
                enProceso = registro;
                procesar(registro);
            }
            enProceso = null;
            consumidor.commitSync();
        } catch (RuntimeException e) {
            medicion.error(tipo(e));
            try (
                Traza.Ambito _ = Traza.continuar(traceparent(enProceso))
            ) {
                log.warn(
                    "El consumidor {} no pudo procesar un lote de {} mensajes;" +
                        " se reintenta en {}: {}",
                    grupo,
                    registros.count(),
                    esperaReintento,
                    e.getMessage(),
                    e
                );
            }
            rebobinar(registros);
            esperar(esperaReintento);
        }
    }

    /**
     * Procesa el mensaje con la traza que trae en el header, la de la
     * operacion que lo encolo.
     */
    private void procesar(ConsumerRecord<String, String> registro) {
        try (Traza.Ambito _ = Traza.continuar(traceparent(registro))) {
            long inicio = System.nanoTime();
            try {
                procesador.accept(registro.key(), registro.value());
                medicion.procesado(System.nanoTime() - inicio);
            } catch (MensajeInvalidoException e) {
                medicion.descartado(tipo(e));
                log.warn(
                    "El consumidor {} descarta el mensaje {}-{} (clave {}): {}",
                    grupo,
                    registro.partition(),
                    registro.offset(),
                    registro.key(),
                    e.getMessage()
                );
            }
        }
    }

    /** El header traceparent del mensaje, o null si no lo trae. */
    static String traceparent(ConsumerRecord<String, String> registro) {
        if (registro == null) {
            return null;
        }
        Header header = registro.headers().lastHeader(Traza.HEADER);
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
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

    /**
     * Nombre simple de la excepcion; si un EJB la envolvio en una
     * EJBException, el de la causa, que es la que dice que paso.
     */
    static String tipo(Throwable error) {
        Throwable causa = error;
        while (causa instanceof EJBException && causa.getCause() != null) {
            causa = causa.getCause();
        }
        return causa.getClass().getSimpleName();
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
}
