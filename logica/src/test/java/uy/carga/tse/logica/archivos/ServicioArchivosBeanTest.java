package uy.carga.tse.logica.archivos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    void tipoMimeSeDetectaPorElContenido(@TempDir Path dir) throws IOException {
        Path png = dir.resolve("png");
        Files.write(png, new byte[] {
            (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0x0d,
        });
        Path pdf = dir.resolve("pdf");
        Files.writeString(pdf, "%PDF-1.7\n");

        // El nombre no pisa lo que dice el contenido
        assertEquals("image/png", ServicioArchivosBean.tipoMime(png, "foto.txt"));
        assertEquals("application/pdf", ServicioArchivosBean.tipoMime(pdf, "archivo"));
    }

    @Test
    void tipoMimeSinFirmaUsaElNombre(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("csv");
        Files.writeString(csv, "matricula,peso\nABC1234,1000\n");

        assertEquals("text/csv", ServicioArchivosBean.tipoMime(csv, "carga.csv"));
    }

    @Test
    void tipoMimePorDefecto(@TempDir Path dir) throws IOException {
        Path binario = dir.resolve("bin");
        Files.write(binario, new byte[] { 0, 1, 2, 3, (byte) 0xfe, (byte) 0xff });

        assertEquals("application/octet-stream", ServicioArchivosBean.tipoMime(binario, "archivo"));
        assertEquals(
            "application/octet-stream",
            ServicioArchivosBean.tipoMime(dir.resolve("no-existe"), "archivo")
        );
    }
}
