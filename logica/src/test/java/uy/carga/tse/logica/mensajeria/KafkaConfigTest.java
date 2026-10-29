package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KafkaConfigTest {

    @Test
    void sinServidoresNoEstaConfigurada() {
        KafkaConfig config = KafkaConfig.fromLookup(
            Map.<String, String>of()::get
        );

        assertFalse(config.configurado());
        assertEquals(Duration.ofSeconds(5), config.intervaloPublicacion());
        assertEquals(Duration.ofSeconds(30), config.esperaReintento());
    }

    @Test
    void leeLosValoresDelEntorno() {
        KafkaConfig config = KafkaConfig.fromLookup(
            Map.of(
                "KAFKA_BOOTSTRAP_SERVERS",
                " kafka:9092 ",
                "KAFKA_PUBLICACION_SEGUNDOS",
                "2",
                "KAFKA_REINTENTO_SEGUNDOS",
                "60"
            )::get
        );

        assertTrue(config.configurado());
        assertEquals("kafka:9092", config.servidores());
        assertEquals(Duration.ofSeconds(2), config.intervaloPublicacion());
        assertEquals(Duration.ofSeconds(60), config.esperaReintento());
    }

    @Test
    void rechazaUnIntervaloInvalido() {
        assertThrows(IllegalStateException.class, () ->
            KafkaConfig.fromLookup(
                Map.of("KAFKA_PUBLICACION_SEGUNDOS", "0")::get
            )
        );
    }
}
