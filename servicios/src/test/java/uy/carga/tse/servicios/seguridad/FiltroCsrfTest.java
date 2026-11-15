package uy.carga.tse.servicios.seguridad;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Cookie;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.servicios.JaxRsFalso;

class FiltroCsrfTest {

    @BeforeAll
    static void instalarJaxRs() {
        // Cookie y NewCookie piden la implementacion de JAX-RS al cargarse
        JaxRsFalso.instalar();
    }

    private final FiltroCsrf filtro = new FiltroCsrf();

    private static ContainerRequestContext request(
        String metodo,
        boolean conCookie,
        String authorization,
        String encabezado
    ) {
        // Fuera del when: mockear Cookie puede inicializar la clase, que llama
        // al RuntimeDelegate falso y rompe el stubbing que este abierto
        Map<String, Cookie> cookies = conCookie
            ? Map.of(CookieSesion.NOMBRE, mock(Cookie.class))
            : Map.of();
        ContainerRequestContext request = mock(ContainerRequestContext.class);
        when(request.getMethod()).thenReturn(metodo);
        when(request.getCookies()).thenReturn(cookies);
        when(request.getHeaderString("Authorization")).thenReturn(
            authorization
        );
        when(request.getHeaderString(FiltroCsrf.ENCABEZADO)).thenReturn(
            encabezado
        );
        return request;
    }

    @Test
    void rechazaUnPostConCookieYSinElEncabezado() {
        assertTrue(FiltroCsrf.debeRechazar("POST", true, false, null));
        assertTrue(FiltroCsrf.debeRechazar("DELETE", true, false, "otro"));
    }

    @Test
    void aceptaUnPostConCookieYElEncabezado() {
        assertFalse(FiltroCsrf.debeRechazar("POST", true, false, "cargauy"));
        assertFalse(FiltroCsrf.debeRechazar("PUT", true, false, "cargauy"));
    }

    @Test
    void noExigeElEncabezadoEnMetodosDeLectura() {
        assertFalse(FiltroCsrf.debeRechazar("GET", true, false, null));
        assertFalse(FiltroCsrf.debeRechazar("HEAD", true, false, null));
        assertFalse(FiltroCsrf.debeRechazar("OPTIONS", true, false, null));
    }

    @Test
    void sinCookieDeSesionNoHayNadaQueFalsificar() {
        // el login y el login de gub.uy llegan sin cookie, tambien desde el movil
        assertFalse(FiltroCsrf.debeRechazar("POST", false, false, null));
    }

    @Test
    void conAuthorizationNoExigeElEncabezado() {
        // el navegador no manda Authorization solo: la request no es falsificable
        assertFalse(FiltroCsrf.debeRechazar("POST", true, true, null));
    }

    @Test
    void elValorDelEncabezadoTieneQueSerExacto() {
        assertTrue(FiltroCsrf.debeRechazar("PATCH", true, false, "Cargauy"));
        assertTrue(FiltroCsrf.debeRechazar("PATCH", true, false, ""));
    }

    @Test
    void filtroRechazaConCsrfInvalidoUnPostSoloConCookie() {
        AccesoDenegadoException e = assertThrows(
            AccesoDenegadoException.class,
            () -> filtro.filter(request("POST", true, null, null))
        );

        assertEquals(CodigoError.CSRF_INVALIDO, e.codigo());
    }

    @Test
    void filtroDejaPasarLasRequestsLegitimas() {
        assertDoesNotThrow(() ->
            filtro.filter(request("POST", true, null, FiltroCsrf.VALOR))
        );
        assertDoesNotThrow(() ->
            filtro.filter(request("POST", true, "Bearer abc", null))
        );
        assertDoesNotThrow(() ->
            filtro.filter(request("POST", false, null, null))
        );
        assertDoesNotThrow(() ->
            filtro.filter(request("GET", true, null, null))
        );
    }
}
