package uy.carga.tse.ingestatracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.MongoTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConsumidorTrackingTest {

    private static final String TOPIC = "tracking-eventos";
    private static final TopicPartition PARTICION = new TopicPartition(
        TOPIC,
        0
    );
    private static final String VALIDO = """
    {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
    "geom":{"type":"Point","coordinates":[-56.1645,-34.9011]}}""";

    private final ConsumidorTracking consumidor = new ConsumidorTracking();
    private final MockConsumer<String, String> kafka = new MockConsumer<>(
        "earliest"
    );

    @BeforeEach
    void preparar() {
        consumidor.consumidor = kafka;
        consumidor.almacen = mock(AlmacenEventos.class);
        consumidor.topic = TOPIC;
        consumidor.esperaReintento = Duration.ZERO;
        kafka.assign(List.of(PARTICION));
        kafka.updateBeginningOffsets(Map.of(PARTICION, 0L));
    }

    private void publicar(long offset, String value) {
        kafka.addRecord(
            new ConsumerRecord<>(TOPIC, 0, offset, "SBA1234", value)
        );
    }

    private OffsetAndMetadata confirmado() {
        return kafka.committed(Set.of(PARTICION)).get(PARTICION);
    }

    @Test
    void guardaElLoteYConfirmaElOffset() {
        publicar(0, VALIDO);
        publicar(1, VALIDO.replace("15:30:00", "15:30:30"));

        consumidor.procesarLote();

        verify(consumidor.almacen).guardar(
            List.of(
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:00Z"),
                    -56.1645,
                    -34.9011
                ),
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:30Z"),
                    -56.1645,
                    -34.9011
                )
            )
        );
        assertEquals(2, confirmado().offset());
    }

    @Test
    void descartaLosMensajesInvalidosYConfirmaIgual() {
        publicar(0, "no es json");
        publicar(1, VALIDO);

        consumidor.procesarLote();

        verify(consumidor.almacen).guardar(
            List.of(
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:00Z"),
                    -56.1645,
                    -34.9011
                )
            )
        );
        assertEquals(2, confirmado().offset());
    }

    @Test
    void siNoSePuedeGuardarNoConfirmaYVuelveAlPrincipioDelLote() {
        when(consumidor.almacen.guardar(anyList())).thenThrow(
            new MongoTimeoutException("sin servidor")
        );
        publicar(0, VALIDO);
        publicar(1, VALIDO);

        consumidor.procesarLote();

        assertNull(confirmado());
        assertEquals(0, kafka.position(PARTICION));
    }

    @Test
    void noHaceNadaSiNoLlegaronMensajes() {
        consumidor.procesarLote();

        assertNull(confirmado());
    }

    @Test
    void exigeLasVariablesDeConexion() {
        assertThrows(IllegalStateException.class, () ->
            consumidor.iniciar(variable -> null)
        );
        assertThrows(IllegalStateException.class, () ->
            consumidor.iniciar(variable ->
                variable.equals("MONGO_URI")
                    ? "mongodb://localhost:27017"
                    : "kafka:9092"
            )
        );
    }
}
