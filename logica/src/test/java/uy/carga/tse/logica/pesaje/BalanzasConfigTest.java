package uy.carga.tse.logica.pesaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BalanzasConfigTest {

    @Test
    void sinVariablesUsaLosValoresPorDefecto() {
        BalanzasConfig c = BalanzasConfig.fromLookup(clave -> null);
        assertEquals(Duration.ofMillis(2000), c.connectTimeout());
        assertEquals(Duration.ofMillis(5000), c.requestTimeout());
        assertEquals(3, c.intentos());
        assertEquals(5, c.breakerFallas());
        assertEquals(Duration.ofSeconds(60), c.breakerAbierto());
        assertEquals(7, c.diasIniciales());
    }

    @Test
    void leeLasVariables() {
        Map<String, String> entorno = Map.of(
            "BALANZAS_INTENTOS",
            "2",
            "BALANZAS_BREAKER_SEGUNDOS",
            " 30 ",
            "AUDITORIA_PESAJE_DIAS_INICIALES",
            "30"
        );
        BalanzasConfig c = BalanzasConfig.fromLookup(entorno::get);
        assertEquals(2, c.intentos());
        assertEquals(Duration.ofSeconds(30), c.breakerAbierto());
        assertEquals(30, c.diasIniciales());
    }

    @Test
    void ignoraLaUrlDeLaVersionAnterior() {
        // Los nodos ahora se registran en el backoffice; la variable vieja no
        // rompe el despliegue
        BalanzasConfig c = BalanzasConfig.fromLookup(
            Map.of("BALANZAS_URL", "ftp://no-es-http")::get
        );
        assertEquals(3, c.intentos());
    }

    @Test
    void rechazaUnEnteroInvalido() {
        Map<String, String> entorno = Map.of(
            "AUDITORIA_PESAJE_DIAS_INICIALES",
            "0"
        );
        assertThrows(IllegalStateException.class, () ->
            BalanzasConfig.fromLookup(entorno::get)
        );
    }
}
