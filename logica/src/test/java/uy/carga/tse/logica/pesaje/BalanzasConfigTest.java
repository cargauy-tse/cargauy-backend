package uy.carga.tse.logica.pesaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BalanzasConfigTest {

    @Test
    void sinVariablesNoEstaConfiguradoYUsaLosValoresPorDefecto() {
        BalanzasConfig c = BalanzasConfig.fromLookup(clave -> null);
        assertFalse(c.configurado());
        assertEquals(Duration.ofMillis(2000), c.connectTimeout());
        assertEquals(Duration.ofMillis(5000), c.requestTimeout());
        assertEquals(3, c.intentos());
        assertEquals(5, c.breakerFallas());
        assertEquals(Duration.ofSeconds(60), c.breakerAbierto());
        assertEquals(Duration.ofMinutes(60), c.intervaloAuditoria());
        assertEquals(7, c.diasIniciales());
    }

    @Test
    void leeLasVariablesYQuitaLaBarraFinalDeLaUrl() {
        Map<String, String> entorno = Map.of(
            "BALANZAS_URL",
            " http://balanzas:3000// ",
            "BALANZAS_INTENTOS",
            "2",
            "AUDITORIA_PESAJE_MINUTOS",
            "15",
            "AUDITORIA_PESAJE_DIAS_INICIALES",
            "30"
        );
        BalanzasConfig c = BalanzasConfig.fromLookup(entorno::get);
        assertTrue(c.configurado());
        assertEquals("http://balanzas:3000", c.url());
        assertEquals(2, c.intentos());
        assertEquals(Duration.ofMinutes(15), c.intervaloAuditoria());
        assertEquals(30, c.diasIniciales());
    }

    @Test
    void rechazaUnaUrlQueNoEsHttp() {
        Map<String, String> entorno = Map.of("BALANZAS_URL", "ftp://balanzas");
        assertThrows(IllegalStateException.class, () ->
            BalanzasConfig.fromLookup(entorno::get)
        );
    }

    @Test
    void rechazaUnEnteroInvalido() {
        Map<String, String> entorno = Map.of("AUDITORIA_PESAJE_MINUTOS", "0");
        assertThrows(IllegalStateException.class, () ->
            BalanzasConfig.fromLookup(entorno::get)
        );
    }
}
