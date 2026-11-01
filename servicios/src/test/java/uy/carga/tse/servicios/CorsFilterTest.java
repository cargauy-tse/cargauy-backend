package uy.carga.tse.servicios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CorsFilterTest {

    private static final String FRONTOFFICE = "https://app.carga.uy";

    private final CorsFilter filtro = new CorsFilter(
        Map.of(
            "FRONTOFFICE_URL",
            FRONTOFFICE + "/",
            "BACKOFFICE_URL",
            "https://admin.carga.uy"
        )::get
    );
    private final ContainerRequestContext request = mock(
        ContainerRequestContext.class
    );
    private final ContainerResponseContext response = mock(
        ContainerResponseContext.class
    );
    private final MultivaluedMap<String, Object> headers =
        new MultivaluedHashMap<>();
    private Response.ResponseBuilder builder;

    @BeforeEach
    void preparar() {
        when(response.getHeaders()).thenReturn(headers);
        builder = JaxRsFalso.instalar();
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void respondeElPreflightSinLlegarAlRecurso() {
        when(request.getMethod()).thenReturn("OPTIONS");

        filtro.filter(request);

        verify(request).abortWith(any(Response.class));
        assertEquals(204, JaxRsFalso.estado(builder));
    }

    @Test
    void lasDemasRequestsSiguen() {
        for (String metodo : new String[] { "GET", "POST", "DELETE" }) {
            ContainerRequestContext otra = mock(ContainerRequestContext.class);
            when(otra.getMethod()).thenReturn(metodo);

            filtro.filter(otra);

            verify(otra, never()).abortWith(any());
        }
    }

    @Test
    void sinOrigenSoloAgregaVary() {
        filtro.filter(request, response);

        assertEquals(Map.of("Vary", List.of("Origin")), headers);
    }

    @Test
    void unOrigenNoPermitidoSoloRecibeVary() {
        when(request.getHeaderString("Origin")).thenReturn(
            "https://evil.example"
        );

        filtro.filter(request, response);

        assertEquals(Map.of("Vary", List.of("Origin")), headers);
    }

    @Test
    void sinOrigenesConfiguradosNoPermiteNinguno() {
        CorsFilter sinOrigenes = new CorsFilter(nombre -> null);
        when(request.getHeaderString("Origin")).thenReturn(FRONTOFFICE);

        sinOrigenes.filter(request, response);

        assertNull(headers.getFirst("Access-Control-Allow-Origin"));
    }

    @Test
    void unOrigenPermitidoRecibeLosEncabezadosCors() {
        // la barra final de FRONTOFFICE_URL se ignora
        when(request.getHeaderString("Origin")).thenReturn(FRONTOFFICE);

        filtro.filter(request, response);

        assertEquals(
            FRONTOFFICE,
            headers.getFirst("Access-Control-Allow-Origin")
        );
        assertEquals(
            "true",
            headers.getFirst("Access-Control-Allow-Credentials")
        );
        assertEquals(List.of("Origin"), headers.get("Vary"));
    }

    @Test
    void conservaUnVaryPrevio() {
        headers.add("Vary", "Accept-Encoding");

        filtro.filter(request, response);

        assertEquals(List.of("Accept-Encoding", "Origin"), headers.get("Vary"));
    }
}
