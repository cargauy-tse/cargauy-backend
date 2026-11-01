package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoDescarga;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.servicios.JaxRsFalso;

class ArchivoResourceTest {

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private static ArchivoResource recurso() {
        JaxRsFalso.instalar();
        ArchivoResource recurso = new ArchivoResource();
        recurso.servicioArchivos = mock(ArchivoServicioLocal.class);
        return recurso;
    }

    @Test
    void descargarDevuelveElContenidoConSusEncabezados() {
        ArchivoResource recurso = recurso();
        InputStream contenido = new ByteArrayInputStream(new byte[3]);
        when(recurso.servicioArchivos.abrirFirmado("firmado")).thenReturn(
            new ArchivoDescarga(
                "itv.pdf",
                "application/pdf",
                3,
                true,
                contenido
            )
        );

        Response r = recurso.descargar("firmado");

        assertEquals(200, r.getStatus());
        assertSame(contenido, r.getEntity());
        assertEquals(
            "application/pdf",
            r.getHeaderString(HttpHeaders.CONTENT_TYPE)
        );
        assertEquals("3", r.getHeaderString(HttpHeaders.CONTENT_LENGTH));
        assertEquals(
            "inline; filename=\"itv.pdf\"; filename*=UTF-8''itv.pdf",
            r.getHeaderString("Content-Disposition")
        );
        assertEquals("nosniff", r.getHeaderString("X-Content-Type-Options"));
        assertEquals("private", r.getHeaderString(HttpHeaders.CACHE_CONTROL));
    }

    @Test
    void unaFirmaInvalidaPropagaLaExcepcionDelServicio() {
        ArchivoResource recurso = recurso();
        when(recurso.servicioArchivos.abrirFirmado("x")).thenThrow(
            new RecursoNoEncontradoException(
                CodigoError.DATOS_INVALIDOS,
                "no existe"
            )
        );

        assertThrows(RecursoNoEncontradoException.class, () ->
            recurso.descargar("x")
        );
    }

    @Test
    void disposicionParaMostrarYParaDescargar() {
        assertEquals(
            "inline; filename=\"itv.pdf\"; filename*=UTF-8''itv.pdf",
            ArchivoResource.disposicion(true, "itv.pdf")
        );
        assertEquals(
            "attachment; filename=\"pagina.html\"; filename*=UTF-8''pagina.html",
            ArchivoResource.disposicion(false, "pagina.html")
        );
    }

    @Test
    void disposicionEscapaComillasYBarras() {
        assertEquals(
            "attachment; filename=\"a_b_c.txt\"; filename*=UTF-8''a%22b%5Cc.txt",
            ArchivoResource.disposicion(false, "a\"b\\c.txt")
        );
    }

    @Test
    void disposicionCodificaNombresNoAscii() {
        assertEquals(
            "inline; filename=\"gu_a de carga*.pdf\";" +
                " filename*=UTF-8''gu%C3%ADa%20de%20carga%2A.pdf",
            ArchivoResource.disposicion(true, "guía de carga*.pdf")
        );
    }
}
