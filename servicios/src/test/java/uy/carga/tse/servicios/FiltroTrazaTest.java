package uy.carga.tse.servicios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import uy.carga.tse.datatypes.traza.Traza;

class FiltroTrazaTest {

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    private final FiltroTraza filtro = new FiltroTraza();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(
        HttpServletResponse.class
    );
    private final FilterChain cadena = mock(FilterChain.class);
    private final AtomicReference<String> traceIdEnLaCadena =
        new AtomicReference<>();

    @BeforeEach
    void preparar() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/guias/1/eventos");
        when(response.getStatus()).thenReturn(201);
        doAnswer(invocacion -> {
            traceIdEnLaCadena.set(MDC.get(Traza.MDC_TRACE_ID));
            return null;
        })
            .when(cadena)
            .doFilter(any(), any());
    }

    @AfterEach
    void limpiar() {
        MDC.clear();
    }

    @Test
    void continuaLaTrazaQueTraeLaRequest() throws Exception {
        when(request.getHeader(Traza.HEADER)).thenReturn(
            "00-" + TRACE_ID + "-00f067aa0ba902b7-01"
        );

        filtro.doFilter(request, response, cadena);

        assertEquals(TRACE_ID, traceIdEnLaCadena.get());
        verify(response).setHeader(Traza.HEADER_RESPUESTA, TRACE_ID);
    }

    @Test
    void sinTrazaIniciaUnaYLaDevuelve() throws Exception {
        filtro.doFilter(request, response, cadena);

        String traceId = traceIdEnLaCadena.get();
        assertTrue(traceId.matches("[0-9a-f]{32}"));
        verify(response).setHeader(Traza.HEADER_RESPUESTA, traceId);
    }

    @Test
    void alTerminarLimpiaElMdc() throws Exception {
        filtro.doFilter(request, response, cadena);

        assertNull(MDC.get(Traza.MDC_TRACE_ID));
        assertNull(MDC.get(Traza.MDC_SPAN_ID));
    }

    @Test
    void limpiaElMdcAunqueLaRequestFalle() throws Exception {
        doThrow(new IllegalStateException("fallo"))
            .when(cadena)
            .doFilter(any(), any());

        assertThrows(IllegalStateException.class, () ->
            filtro.doFilter(request, response, cadena)
        );
        assertNull(MDC.get(Traza.MDC_TRACE_ID));
    }
}
