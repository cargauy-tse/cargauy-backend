package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

import jakarta.ejb.EJBException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;
import uy.carga.tse.datatypes.traza.Traza;

class ConsumidorMensajesTest {

    private static final String TOPICO = "viaje-finalizado";
    private static final TopicPartition PARTICION = new TopicPartition(
        TOPICO,
        0
    );

    private static final TopicPartition OTRA_PARTICION = new TopicPartition(
        TOPICO,
        1
    );
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final Duration LIMITE = Duration.ofSeconds(5);

    private final MockConsumer<String, String> kafka = new MockConsumer<>(
        "earliest"
    );
    private final List<String> procesados = new ArrayList<>();
    private final List<String> trazas = new ArrayList<>();
    private RuntimeException fallaCon;

    private final ConsumidorMensajes consumidor = new ConsumidorMensajes(
        kafka,
        TOPICO,
        "grupo",
        (clave, valor) -> {
            if (fallaCon != null && valor.equals("falla")) {
                throw fallaCon;
            }
            procesados.add(valor);
            trazas.add(MDC.get(Traza.MDC_TRACE_ID));
        },
        Duration.ZERO
    );

    @BeforeEach
    void suscribir() {
        kafka.subscribe(List.of(TOPICO));
        kafka.rebalance(List.of(PARTICION));
        kafka.updateBeginningOffsets(Map.of(PARTICION, 0L));
    }

    private void llega(long offset, String valor) {
        kafka.addRecord(
            new ConsumerRecord<>(TOPICO, 0, offset, "clave", valor)
        );
    }

    private Long confirmado() {
        var offset = kafka.committed(Set.of(PARTICION)).get(PARTICION);
        return offset == null ? null : offset.offset();
    }

    @Test
    void procesaElLoteYConfirmaElOffset() {
        llega(0, "a");
        llega(1, "b");

        consumidor.procesarLote();

        assertEquals(List.of("a", "b"), procesados);
        assertEquals(2L, confirmado());
    }

    @Test
    void procesaCadaMensajeConLaTrazaQueTrae() {
        ConsumerRecord<String, String> conTraza = new ConsumerRecord<>(
            TOPICO,
            0,
            0,
            "clave",
            "a"
        );
        conTraza
            .headers()
            .add(
                Traza.HEADER,
                ("00-" + TRACE_ID + "-00f067aa0ba902b7-01").getBytes(
                    StandardCharsets.UTF_8
                )
            );
        kafka.addRecord(conTraza);
        llega(1, "b");

        consumidor.procesarLote();

        assertEquals(TRACE_ID, trazas.get(0));
        // Sin header: una operacion nueva
        assertTrue(trazas.get(1).matches("[0-9a-f]{32}"));
        assertNotEquals(TRACE_ID, trazas.get(1));
        assertNull(MDC.get(Traza.MDC_TRACE_ID));
    }

    @Test
    void descartaElMensajeInvalidoYSigueConElLote() {
        fallaCon = new MensajeInvalidoException("formato");
        llega(0, "falla");
        llega(1, "b");

        consumidor.procesarLote();

        assertEquals(List.of("b"), procesados);
        assertEquals(2L, confirmado());
    }

    @Test
    void siFallaNoConfirmaYVuelveAlPrincipioDelLote() {
        fallaCon = new IllegalStateException("balanzas caidas");
        llega(0, "a");
        llega(1, "falla");

        consumidor.procesarLote();

        assertNull(confirmado());
        assertEquals(0L, kafka.position(PARTICION));
    }

    @Test
    void cuentaProcesadosDescartadosYErroresPorTipo() {
        ConsumidorMensajes medido = new ConsumidorMensajes(
            kafka,
            TOPICO,
            "grupo",
            (clave, valor) -> {
                switch (valor) {
                    case "invalido" -> throw new MensajeInvalidoException("x");
                    case "falla" -> throw new EJBException(
                        new IllegalStateException("balanzas caidas")
                    );
                    default -> procesados.add(valor);
                }
            },
            Duration.ZERO,
            new Medicion()
        );
        llega(0, "a");
        llega(1, "invalido");
        llega(2, "falla");

        medido.procesarLote();

        MedicionDto foto = medido.medicion.foto();
        assertEquals(1, foto.procesados());
        assertEquals(1, foto.descartados());
        assertEquals(
            Map.of("MensajeInvalidoException", 1L, "IllegalStateException", 1L),
            foto.errores()
        );
        assertEquals(1, foto.latenciaMs().muestras());
    }

    @Test
    void elLagEsLoQueFaltaLeerEnLasParticionesAsignadas() {
        kafka.updateEndOffsets(Map.of(PARTICION, 10L));
        llega(0, "a");
        llega(1, "b");

        consumidor.procesarLote();

        assertEquals(8L, consumidor.medicion.foto().lag());
    }

    @Test
    void sinParticionesAsignadasElLagNoSeSabe() {
        kafka.rebalance(List.of());

        assertNull(consumidor.lag());
    }

    @Test
    void elTipoDeErrorEsElDeLaCausaSiUnEjbLoEnvolvio() {
        assertEquals(
            "IllegalStateException",
            ConsumidorMensajes.tipo(
                new EJBException(new EJBException(new IllegalStateException()))
            )
        );
        assertEquals(
            "EJBException",
            ConsumidorMensajes.tipo(new EJBException())
        );
    }

    @Test
    void noConfirmaNadaSiNoLlegaronMensajes() {
        consumidor.procesarLote();

        assertNull(confirmado());
        assertTrue(procesados.isEmpty());
    }

    @Test
    void siFallaElCommitVuelveAlPrincipioDelLote() {
        MockConsumer<String, String> espiado = spy(kafka);
        doThrow(new CommitFailedException()).when(espiado).commitSync();
        ConsumidorMensajes conCommitFallido = new ConsumidorMensajes(
            espiado,
            TOPICO,
            "grupo",
            (clave, valor) -> procesados.add(valor),
            Duration.ZERO
        );
        llega(0, "a");
        llega(1, "b");

        assertDoesNotThrow(conCommitFallido::procesarLote);

        assertNull(confirmado());
        assertEquals(0L, kafka.position(PARTICION));
    }

    @Test
    void siFallaVuelveAlPrincipioDeCadaParticionDelLote() {
        kafka.rebalance(List.of(PARTICION, OTRA_PARTICION));
        kafka.updateBeginningOffsets(Map.of(PARTICION, 0L, OTRA_PARTICION, 0L));
        fallaCon = new IllegalStateException("balanzas caidas");
        kafka.addRecord(new ConsumerRecord<>(TOPICO, 1, 5, "otra", "x"));
        kafka.addRecord(new ConsumerRecord<>(TOPICO, 1, 6, "otra", "y"));
        llega(3, "falla");

        consumidor.procesarLote();

        assertEquals(3L, kafka.position(PARTICION));
        assertEquals(5L, kafka.position(OTRA_PARTICION));
    }

    @Test
    void noRebobinaUnaParticionQueSePerdioEnUnRebalanceo() {
        ConsumidorMensajes conRebalanceo = new ConsumidorMensajes(
            kafka,
            TOPICO,
            "grupo",
            (clave, valor) -> {
                // Mientras se procesa, Kafka le asigna la particion a otra
                // instancia
                kafka.rebalance(List.of(OTRA_PARTICION));
                throw new IllegalStateException("falla");
            },
            Duration.ZERO
        );
        llega(0, "a");

        assertDoesNotThrow(conRebalanceo::procesarLote);
        assertNull(confirmado());
    }

    @Test
    void consumirSeSuscribeProcesaYAlDetenerseCierraElConsumidor() {
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        List<String> recibidos = new ArrayList<>();
        ConsumidorMensajes loop = new ConsumidorMensajes(
            nuevo,
            TOPICO,
            "grupo",
            (clave, valor) -> recibidos.add(valor),
            Duration.ZERO
        );
        nuevo.schedulePollTask(() -> {
            nuevo.rebalance(List.of(PARTICION));
            nuevo.updateBeginningOffsets(Map.of(PARTICION, 0L));
            nuevo.addRecord(new ConsumerRecord<>(TOPICO, 0, 0, "clave", "a"));
        });
        nuevo.schedulePollTask(loop::detener);

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        assertEquals(Set.of(TOPICO), nuevo.subscription());
        assertEquals(List.of("a"), recibidos);
        assertTrue(nuevo.closed());
    }

    @Test
    void consumirSigueDespuesDeUnErrorDelPoll() {
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        List<String> recibidos = new ArrayList<>();
        ConsumidorMensajes loop = new ConsumidorMensajes(
            nuevo,
            TOPICO,
            "grupo",
            (clave, valor) -> recibidos.add(valor),
            Duration.ZERO
        );
        nuevo.schedulePollTask(() ->
            nuevo.setPollException(new KafkaException("broker caido"))
        );
        nuevo.schedulePollTask(() -> {
            nuevo.rebalance(List.of(PARTICION));
            nuevo.updateBeginningOffsets(Map.of(PARTICION, 0L));
            nuevo.addRecord(new ConsumerRecord<>(TOPICO, 0, 0, "clave", "a"));
        });
        nuevo.schedulePollTask(loop::detener);

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        assertEquals(List.of("a"), recibidos);
        assertTrue(nuevo.closed());
    }

    @Test
    void siLoInterrumpenEnLaEsperaDelReintentoTermina() {
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        ConsumidorMensajes loop = new ConsumidorMensajes(
            nuevo,
            TOPICO,
            "grupo",
            (clave, valor) -> {
                throw new IllegalStateException("falla");
            },
            Duration.ofMinutes(1)
        );
        nuevo.schedulePollTask(() -> {
            nuevo.rebalance(List.of(PARTICION));
            nuevo.updateBeginningOffsets(Map.of(PARTICION, 0L));
            nuevo.addRecord(new ConsumerRecord<>(TOPICO, 0, 0, "clave", "a"));
            Thread.currentThread().interrupt();
        });

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        assertTrue(nuevo.closed());
    }

    @Test
    void propiedadesConfirmanAManoYLeenDesdeElPrincipio() {
        Properties propiedades = ConsumidorMensajes.propiedades(
            "kafka:9092",
            "grupo"
        );

        assertEquals(
            "kafka:9092",
            propiedades.get(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG)
        );
        assertEquals("grupo", propiedades.get(ConsumerConfig.GROUP_ID_CONFIG));
        assertFalse(
            (Boolean) propiedades.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG)
        );
        assertEquals(
            "earliest",
            propiedades.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG)
        );
        assertEquals(
            ConsumidorMensajes.MENSAJES_POR_LOTE,
            propiedades.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG)
        );
    }
}
