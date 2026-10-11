package uy.carga.tse.logica.archivos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.entidades.Archivo;

class ArchivoServicioTest {

    @Test
    void nombreArchivoDescartaLosDirectorios() {
        assertEquals(
            "itv.pdf",
            ArchivoServicio.nombreArchivo("C:\\docs\\itv.pdf")
        );
        assertEquals("itv.pdf", ArchivoServicio.nombreArchivo("../../itv.pdf"));
        assertEquals("archivo", ArchivoServicio.nombreArchivo("carpeta/"));
        assertEquals("archivo", ArchivoServicio.nombreArchivo(null));
    }

    @Test
    void nombreArchivoLargoConservaLaExtension() {
        String nombre = ArchivoServicio.nombreArchivo("a".repeat(300) + ".pdf");

        assertEquals(ArchivoServicio.LARGO_MAXIMO_NOMBRE, nombre.length());
        assertTrue(nombre.endsWith(".pdf"));
    }

    @Test
    void tipoMimeSeDetectaPorElContenido(@TempDir Path dir) throws IOException {
        Path png = dir.resolve("png");
        Files.write(png, new byte[] {
            (byte) 0x89,
            'P',
            'N',
            'G',
            '\r',
            '\n',
            0x1a,
            '\n',
            0,
            0,
            0,
            0x0d,
        });
        Path pdf = dir.resolve("pdf");
        Files.writeString(pdf, "%PDF-1.7\n");

        // El nombre no pisa lo que dice el contenido
        assertEquals("image/png", ArchivoServicio.tipoMime(png, "foto.txt"));
        assertEquals(
            "application/pdf",
            ArchivoServicio.tipoMime(pdf, "archivo")
        );
    }

    @Test
    void tipoMimeSinFirmaUsaElNombre(@TempDir Path dir) throws IOException {
        Path csv = dir.resolve("csv");
        Files.writeString(csv, "matricula,peso\nABC1234,1000\n");

        assertEquals("text/csv", ArchivoServicio.tipoMime(csv, "carga.csv"));
    }

    @Test
    void tipoMimePorDefecto(@TempDir Path dir) throws IOException {
        Path binario = dir.resolve("bin");
        Files.write(binario, new byte[] {
            0,
            1,
            2,
            3,
            (byte) 0xfe,
            (byte) 0xff,
        });

        assertEquals(
            "application/octet-stream",
            ArchivoServicio.tipoMime(binario, "archivo")
        );
        assertEquals(
            "application/octet-stream",
            ArchivoServicio.tipoMime(dir.resolve("no-existe"), "archivo")
        );
    }

    @Test
    void eliminarHuerfanoBorraElContenidoAlConfirmar(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        UUID archivoId = UUID.randomUUID();
        Archivo archivo = guardado(servicio);
        Path ruta = servicio.almacenamiento.ruta(archivo.getClave());
        when(servicio.archivoRepositorio.findById(archivoId)).thenReturn(
            Optional.of(archivo)
        );

        assertTrue(servicio.eliminarHuerfano(archivoId));

        verify(servicio.archivoRepositorio).delete(archivo);
        assertTrue(Files.exists(ruta));
        alTerminar(servicio, Status.STATUS_COMMITTED);
        assertFalse(Files.exists(ruta));
    }

    @Test
    void eliminarHuerfanoConservaElContenidoSiHayRollback(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        UUID archivoId = UUID.randomUUID();
        Archivo archivo = guardado(servicio);
        when(servicio.archivoRepositorio.findById(archivoId)).thenReturn(
            Optional.of(archivo)
        );

        servicio.eliminarHuerfano(archivoId);

        alTerminar(servicio, Status.STATUS_ROLLEDBACK);
        assertTrue(
            Files.exists(servicio.almacenamiento.ruta(archivo.getClave()))
        );
    }

    @Test
    void eliminarHuerfanoNoBorraUnArchivoAdjunto(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        UUID archivoId = UUID.randomUUID();
        when(servicio.adjuntoRepositorio.referencias(archivoId)).thenReturn(1L);

        assertFalse(servicio.eliminarHuerfano(archivoId));

        verify(servicio.archivoRepositorio, never()).delete(any());
        verifyNoInteractions(servicio.transacciones);
    }

    @Test
    void eliminarHuerfanoInexistente(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        assertFalse(servicio.eliminarHuerfano(UUID.randomUUID()));

        verify(servicio.archivoRepositorio, never()).delete(any());
    }

    private static ArchivoServicio servicio(Path dir) {
        ArchivoServicio servicio = new ArchivoServicio();
        servicio.archivoRepositorio = mock(ArchivoRepositorio.class);
        servicio.adjuntoRepositorio = mock(ArchivoAdjuntoRepositorio.class);
        servicio.transacciones = mock(TransactionSynchronizationRegistry.class);
        servicio.almacenamiento = new AlmacenamientoDisco();
        servicio.almacenamiento.iniciar(
            Map.of(AlmacenamientoDisco.VARIABLE_DIRECTORIO, dir.toString())::get
        );
        return servicio;
    }

    /** Archivo con contenido en disco. */
    private static Archivo guardado(ArchivoServicio servicio) {
        Archivo archivo = new Archivo();
        archivo.setClave(servicio.almacenamiento.generarClave());
        servicio.almacenamiento.guardar(
            archivo.getClave(),
            new ByteArrayInputStream(new byte[] { 1, 2, 3 })
        );
        return archivo;
    }

    /** Termina la transaccion con el estado dado, ejecutando los callbacks registrados. */
    private static void alTerminar(ArchivoServicio servicio, int estado) {
        ArgumentCaptor<Synchronization> sincronizacion =
            ArgumentCaptor.forClass(Synchronization.class);
        verify(servicio.transacciones).registerInterposedSynchronization(
            sincronizacion.capture()
        );
        sincronizacion.getValue().afterCompletion(estado);
    }
}
