package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ConsumidorMensajesTest {

    private static final String TOPICO = "viaje-finalizado";
    private static final TopicPartition PARTICION = new TopicPartition(
        TOPICO,
        0
    );

    private final MockConsumer<String, String> kafka = new MockConsumer<>(
        "earliest"
    );
    private final List<String> procesados = new ArrayList<>();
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
}
