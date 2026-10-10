package uy.carga.tse.logica.seguridad.gubuy;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class CircuitBreakerTest {

    /** Reloj que se puede adelantar a mano. */
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-10-08T12:00:00Z");

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static String fail() {
        throw new GubUyUnavailableException("caido");
    }

    @Test
    void seAbreTrasLasFallasConsecutivasYFallaRapidoSinLlamar() {
        var clock = new MutableClock();
        var cb = new CircuitBreaker(3, Duration.ofSeconds(30), clock);
        for (int i = 0; i < 3; i++) {
            assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        }
        assertEquals(CircuitBreaker.State.OPEN, cb.state());

        int[] llamadas = {0};
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(() -> { llamadas[0]++; return "x"; }));
        assertEquals(0, llamadas[0], "abierto: no debe ejecutar el pedido");
    }

    @Test
    void pasaAHalfOpenYSeCierraSiLaPruebaTieneExito() {
        var clock = new MutableClock();
        var cb = new CircuitBreaker(1, Duration.ofSeconds(30), clock);
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        clock.now = clock.now.plusSeconds(31);

        assertEquals("ok", cb.execute(() -> "ok"));
        assertEquals(CircuitBreaker.State.CLOSED, cb.state());
    }

    @Test
    void siLaPruebaFallaVuelveAAbrirse() {
        var clock = new MutableClock();
        var cb = new CircuitBreaker(1, Duration.ofSeconds(30), clock);
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        clock.now = clock.now.plusSeconds(31);

        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        assertEquals(CircuitBreaker.State.OPEN, cb.state());
    }

    @Test
    void unRechazoDeAutenticacionNoCuentaComoFalla() {
        var cb = new CircuitBreaker(2, Duration.ofSeconds(30), new MutableClock());
        for (int i = 0; i < 5; i++) {
            assertThrows(GubUyAuthException.class, () -> cb.execute(() -> {
                throw new GubUyAuthException("invalid_grant", "x");
            }));
        }
        assertEquals(CircuitBreaker.State.CLOSED, cb.state());
    }

    @Test
    void unExitoReiniciaElContadorDeFallas() {
        var cb = new CircuitBreaker(3, Duration.ofSeconds(30), new MutableClock());
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        cb.execute(() -> "ok");
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        assertThrows(GubUyUnavailableException.class, () -> cb.execute(CircuitBreakerTest::fail));
        assertEquals(CircuitBreaker.State.CLOSED, cb.state());
    }
}
