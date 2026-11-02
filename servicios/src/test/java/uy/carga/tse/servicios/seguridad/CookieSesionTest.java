package uy.carga.tse.servicios.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.ws.rs.core.NewCookie;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uy.carga.tse.servicios.JaxRsFalso;

/**
 * Solo la vigencia y el flag Secure: armar la cookie necesita la implementacion de JAX-RS, que
 * la da el servidor.
 */
class CookieSesionTest {

    @BeforeAll
    static void instalarJaxRs() {
        // Cookie y NewCookie piden la implementacion de JAX-RS al cargarse
        JaxRsFalso.instalar();
    }

    private static final Instant AHORA = Instant.parse("2026-10-13T12:00:00Z");

    @Test
    void secureEstaActivadoSalvoQueSeDesactive() {
        assertTrue(CookieSesion.secure(nombre -> null));
        assertTrue(CookieSesion.secure(nombre -> " "));
        assertTrue(CookieSesion.secure(nombre -> "true"));
        assertFalse(CookieSesion.secure(nombre -> "false"));
    }

    @Test
    void laVigenciaDeLaCookieEsLaDelToken() {
        assertEquals(
            1800,
            CookieSesion.segundosHasta(
                AHORA.plus(Duration.ofMinutes(30)),
                AHORA
            )
        );
    }

    @Test
    void unTokenVencidoDaCero() {
        assertEquals(
            0,
            CookieSesion.segundosHasta(AHORA.minusSeconds(5), AHORA)
        );
        assertEquals(0, CookieSesion.segundosHasta(AHORA, AHORA));
    }

    @Test
    void unaVigenciaMuyLargaNoDesbordaElEntero() {
        assertEquals(
            Integer.MAX_VALUE,
            CookieSesion.segundosHasta(
                AHORA.plus(Duration.ofDays(365L * 100)),
                AHORA
            )
        );
    }

    @Test
    void emitirArmaUnaCookieHttpOnlyLaxDeLaApiConLaVigenciaDelToken() {
        NewCookie cookie = CookieSesion.emitir(
            "token",
            Instant.now().plus(Duration.ofMinutes(30))
        );

        assertEquals(CookieSesion.NOMBRE, cookie.getName());
        assertEquals("token", cookie.getValue());
        assertEquals("/api", cookie.getPath());
        assertTrue(cookie.isHttpOnly());
        assertEquals(NewCookie.SameSite.LAX, cookie.getSameSite());
        assertEquals(CookieSesion.secure(System::getenv), cookie.isSecure());
        assertTrue(
            cookie.getMaxAge() > 1790 && cookie.getMaxAge() <= 1800,
            "maxAge " + cookie.getMaxAge()
        );
    }

    @Test
    void borrarDaUnaCookieVaciaYVencidaConElMismoNombreYRuta() {
        NewCookie cookie = CookieSesion.borrar();

        assertEquals(CookieSesion.NOMBRE, cookie.getName());
        assertEquals("", cookie.getValue());
        assertEquals("/api", cookie.getPath());
        assertEquals(0, cookie.getMaxAge());
        assertTrue(cookie.isHttpOnly());
    }
}
