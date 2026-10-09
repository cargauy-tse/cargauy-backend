package uy.carga.tse.logica.archivos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ServicioArchivosBeanTest {

    @Test
    void nombreArchivoDescartaLosDirectorios() {
        assertEquals("itv.pdf", ServicioArchivosBean.nombreArchivo("C:\\docs\\itv.pdf"));
        assertEquals("itv.pdf", ServicioArchivosBean.nombreArchivo("../../itv.pdf"));
        assertEquals("archivo", ServicioArchivosBean.nombreArchivo("carpeta/"));
        assertEquals("archivo", ServicioArchivosBean.nombreArchivo(null));
    }

    @Test
    void nombreArchivoLargoConservaLaExtension() {
        String nombre = ServicioArchivosBean.nombreArchivo("a".repeat(300) + ".pdf");

        assertEquals(ServicioArchivosBean.LARGO_MAXIMO_NOMBRE, nombre.length());
        assertTrue(nombre.endsWith(".pdf"));
    }

    @Test
    void tipoMimePorDefecto() {
        assertEquals("application/octet-stream", ServicioArchivosBean.tipoMime(null));
        assertEquals("application/octet-stream", ServicioArchivosBean.tipoMime(" "));
        assertEquals("image/png", ServicioArchivosBean.tipoMime(" Image/PNG "));
    }
}
