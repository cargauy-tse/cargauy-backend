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
    void sinCredencialesNoMandaUsernameToken() {
        PdiConfig c = de(Map.of("PDI_URL", "https://pdi.ejemplo.uy/sbi"));
        assertFalse(c.conCredenciales());
        assertNull(c.usuario());
        assertNull(c.clave());
    }

    @Test
    void leeLasCredencialesSobreHttps() {
        PdiConfig c = de(
            Map.of(
                "PDI_URL",
                "https://pdi.ejemplo.uy/sbi",
                "PDI_USUARIO",
                " cargauy ",
                "PDI_CLAVE",
                " con espacios "
            )
        );
        assertTrue(c.conCredenciales());
        assertEquals("cargauy", c.usuario());
        assertEquals(" con espacios ", c.clave());
    }

    @Test
    void rechazaUsuarioSinClaveYClaveSinUsuario() {
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_USUARIO", "cargauy"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_CLAVE", "s3cr3t"))
        );
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_USUARIO", "cargauy", "PDI_CLAVE", "  "))
        );
    }

    @Test
    void rechazaCredencialesSobreHttp() {
        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () ->
                de(
                    Map.of(
                        "PDI_URL",
                        "http://pdi:3000/sbi",
                        "PDI_USUARIO",
                        "cargauy",
                        "PDI_CLAVE",
                        "s3cr3t"
                    )
                )
        );
        assertTrue(e.getMessage().contains("https"));
    }

    @Test
    void permiteCredencialesSobreHttpSoloSiSePideExplicitamente() {
        PdiConfig c = de(
            Map.of(
                "PDI_URL",
                "http://pdi:3000/sbi",
                "PDI_USUARIO",
                "cargauy",
                "PDI_CLAVE",
                "s3cr3t",
                "PDI_PERMITIR_HTTP",
                "true"
            )
        );
        assertTrue(c.conCredenciales());
        assertThrows(IllegalStateException.class, () ->
            de(Map.of("PDI_PERMITIR_HTTP", "si"))
        );
    }

    @Test
    void sinCredencialesHttpSigueAndando() {
        assertTrue(de(Map.of("PDI_URL", "http://pdi:3000/sbi")).configurada());
    }

    @Test
    void toStringNoMuestraLaClave() {
        PdiConfig c = de(
            Map.of(
                "PDI_URL",
                "https://pdi.ejemplo.uy/sbi",
                "PDI_USUARIO",
                "cargauy",
                "PDI_CLAVE",
                "s3cr3t"
            )
        );
        assertFalse(c.toString().contains("s3cr3t"));
        assertTrue(c.toString().contains("cargauy"));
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
