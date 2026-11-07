package uy.carga.tse.datatypes.traza;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class TrazaTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACEPARENT =
        "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

    @AfterEach
    void limpiar() {
        MDC.clear();
    }

    @Test
    void continuaLaOperacionQueLlegaConUnTramoNuevo() {
        try (Traza.Ambito ambito = Traza.continuar(TRACEPARENT)) {
            assertEquals(TRACE_ID, MDC.get(Traza.MDC_TRACE_ID));
            String spanId = MDC.get(Traza.MDC_SPAN_ID);
            assertTrue(spanId.matches("[0-9a-f]{16}"));
            assertNotEquals("00f067aa0ba902b7", spanId);
        }
    }

    @Test
    void sinTraceparentIniciaUnaOperacionNueva() {
        try (Traza.Ambito ambito = Traza.continuar(null)) {
            assertTrue(MDC.get(Traza.MDC_TRACE_ID).matches("[0-9a-f]{32}"));
            assertTrue(MDC.get(Traza.MDC_SPAN_ID).matches("[0-9a-f]{16}"));
        }
    }

    @Test
    void conUnTraceparentInvalidoIniciaUnaOperacionNueva() {
        try (Traza.Ambito ambito = Traza.continuar("cualquier-cosa")) {
            assertNotEquals(TRACE_ID, MDC.get(Traza.MDC_TRACE_ID));
            assertTrue(MDC.get(Traza.MDC_TRACE_ID).matches("[0-9a-f]{32}"));
        }
    }

    @Test
    void rechazaLosTraceparentQueNoCumplenElFormato() {
        assertNull(Traza.traceId("ff-" + TRACE_ID + "-00f067aa0ba902b7-01"));
        assertNull(
            Traza.traceId("00-" + "0".repeat(32) + "-00f067aa0ba902b7-01")
        );
        assertNull(Traza.traceId("00-" + TRACE_ID + "-0000000000000000-01"));
        assertNull(
            Traza.traceId(
                "00-" + TRACE_ID.toUpperCase() + "-00f067aa0ba902b7-01"
            )
        );
        assertNull(Traza.traceId(TRACEPARENT + "-extra"));
        assertNull(Traza.traceId(""));
    }

    @Test
    void aceptaVersionesFuturasConCamposDeMas() {
        assertEquals(
            TRACE_ID,
            Traza.traceId("01-" + TRACE_ID + "-00f067aa0ba902b7-01-extra")
        );
    }

    @Test
    void elTraceparentActualLlevaElTramoActivoComoPadre() {
        try (Traza.Ambito ambito = Traza.continuar(TRACEPARENT)) {
            assertEquals(
                "00-" + TRACE_ID + "-" + MDC.get(Traza.MDC_SPAN_ID) + "-01",
                Traza.traceparentActual()
            );
        }
    }

    @Test
    void sinOperacionActivaNoHayTraceparent() {
        assertNull(Traza.traceparentActual());
        assertNull(Traza.traceIdActual());
    }

    @Test
    void alCerrarElAmbitoLimpiaElMdc() {
        try (Traza.Ambito ambito = Traza.iniciar()) {
            assertTrue(Traza.traceIdActual() != null);
        }
        assertNull(MDC.get(Traza.MDC_TRACE_ID));
        assertNull(MDC.get(Traza.MDC_SPAN_ID));
    }

    @Test
    void alCerrarUnAmbitoAnidadoRestauraElDeAfuera() {
        try (Traza.Ambito afuera = Traza.continuar(TRACEPARENT)) {
            String spanAfuera = MDC.get(Traza.MDC_SPAN_ID);
            try (Traza.Ambito adentro = Traza.iniciar()) {
                assertNotEquals(TRACE_ID, Traza.traceIdActual());
            }
            assertEquals(TRACE_ID, Traza.traceIdActual());
            assertEquals(spanAfuera, MDC.get(Traza.MDC_SPAN_ID));
        }
    }
}
