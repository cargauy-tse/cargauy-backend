package uy.carga.tse.logica.autenticacion.gubuy;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PdiConfigTest {

    private static PdiConfig de(Map<String, String> env) {
        return PdiConfig.fromLookup(env::get);
    }

    @Test
    void sinVariablesNoHayPdiYUsaLosValoresPorDefecto() {
        PdiConfig c = de(Map.of());
        assertFalse(c.configurada());
        assertEquals(Duration.ofMillis(2000), c.connectTimeout());
        assertEquals(Duration.ofMillis(3000), c.requestTimeout());
        assertEquals(2, c.intentos());
        assertEquals(5, c.breakerFailureThreshold());
        assertEquals(Duration.ofSeconds(30), c.breakerOpenDuration());
    }

    @Test
    void urlVaciaEquivaleANoConfigurada() {
        assertFalse(de(Map.of("PDI_URL", "   ")).configurada());
    }

    @Test
    void quitaLasBarrasFinalesYLeeLosValores() {
        PdiConfig c = de(
            Map.of(
                "PDI_URL",
                " http://pdi:3000/ServicioBasicoInformacion/ ",
                "PDI_INTENTOS",
                "3",
                "PDI_REQUEST_TIMEOUT_MS",
                "500"
            )
        );
        assertTrue(c.configurada());
        assertEquals("http://pdi:3000/ServicioBasicoInformacion", c.url());
        assertEquals(3, c.intentos());
        assertEquals(Duration.ofMillis(500), c.requestTimeout());
    }

    @Test
    void rechazaUrlsInvalidas() {
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_URL", "ftp://x/y"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_URL", "no es url"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_URL", "http://"))
        );
    }

    @Test
    void rechazaEnterosInvalidos() {
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_INTENTOS", "0"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_INTENTOS", "dos"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_BREAKER_SEGUNDOS", "-1"))
        );
    }
}
