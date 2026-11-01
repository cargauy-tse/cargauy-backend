package uy.carga.tse.logica.archivos;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.ArchivoAdjunto;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoDescarga;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.testsupport.Entidades;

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

    @Test
    void urlLlevaLaBaseYUnIdFirmado(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Archivo archivo = guardado(servicio);
        when(servicio.archivoRepositorio.findById(archivo.getId())).thenReturn(
            Optional.of(archivo)
        );

        String url = servicio.url(archivo);

        String prefijo = FirmaArchivosTest.URL_BASE + "/archivos/";
        assertTrue(url.startsWith(prefijo), url);
        String idFirmado = url.substring(prefijo.length());
        assertEquals(archivo.getId(), servicio.firma.verificar(idFirmado));
    }

    @Test
    void abrirFirmadoDevuelveElContenidoYLosMetadatos(@TempDir Path dir)
        throws IOException {
        ArchivoServicio servicio = servicio(dir);
        Archivo archivo = guardado(servicio);
        when(servicio.archivoRepositorio.findById(archivo.getId())).thenReturn(
            Optional.of(archivo)
        );

        ArchivoDescarga descarga = servicio.abrirFirmado(
            servicio.firma.firmar(archivo.getId())
        );

        assertEquals("permiso.pdf", descarga.nombre());
        assertEquals("application/pdf", descarga.tipoMime());
        assertEquals(3L, descarga.tamano());
        assertTrue(descarga.seMuestraEnNavegador());
        try (InputStream contenido = descarga.contenido()) {
            assertArrayEquals(new byte[] { 1, 2, 3 }, contenido.readAllBytes());
        }
    }

    @Test
    void abrirFirmadoDeUnArchivoBorradoDa404(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        String idFirmado = servicio.firma.firmar(UUID.randomUUID());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.abrirFirmado(idFirmado)
        );
        assertEquals(CodigoError.ARCHIVO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void abrirFirmadoInvalidoNoConsultaLaBase(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.abrirFirmado("no-firmado")
        );
        verifyNoInteractions(servicio.archivoRepositorio);
    }

    @Test
    void abrirFirmadoVencidoNoConsultaLaBase(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        String idFirmado = servicio.firma.firmar(UUID.randomUUID());
        servicio.firma.reloj = Clock.offset(
            servicio.firma.reloj,
            FirmaArchivos.VIGENCIA_POR_DEFECTO
        );

        assertThrows(AccesoDenegadoException.class, () ->
            servicio.abrirFirmado(idFirmado)
        );
        verifyNoInteractions(servicio.archivoRepositorio);
    }

    @Test
    void seMuestraEnNavegadorSoloParaTiposSeguros() {
        assertTrue(ArchivoServicio.seMuestraEnNavegador("application/pdf"));
        assertTrue(ArchivoServicio.seMuestraEnNavegador("image/png"));
        assertFalse(ArchivoServicio.seMuestraEnNavegador("text/html"));
        assertFalse(ArchivoServicio.seMuestraEnNavegador("image/svg+xml"));
        assertFalse(
            ArchivoServicio.seMuestraEnNavegador("application/octet-stream")
        );
        assertFalse(ArchivoServicio.seMuestraEnNavegador(null));
    }

    @Test
    void adjuntosBuscaTodasLasEntidadesEnUnaConsulta(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        InspeccionTecnicaVehicular itv = Entidades.conId(
            new InspeccionTecnicaVehicular()
        );
        Archivo primero = archivo("primero.pdf");
        Archivo segundo = archivo("segundo.pdf");
        Archivo deItv = archivo("itv.pdf");
        when(
            servicio.adjuntoRepositorio.deEntidades(
                List.of(permiso.getId(), itv.getId()),
                "archivo"
            )
        ).thenReturn(
            List.of(
                vinculo(permiso, primero),
                vinculo(permiso, segundo),
                vinculo(itv, deItv)
            )
        );

        Adjuntos adjuntos = servicio.adjuntos("archivo", permiso, null, itv);

        // De cada relacion queda el primero en orden de alta
        assertEquals("primero.pdf", adjuntos.nombreArchivo(permiso, "archivo"));
        assertEquals(servicio.url(primero), adjuntos.url(permiso, "archivo"));
        assertEquals("itv.pdf", adjuntos.nombreArchivo(itv, "archivo"));
        assertNull(adjuntos.nombreArchivo(itv, "otra"));
        assertNull(adjuntos.url(null, "archivo"));
        // Y todos, en orden de alta
        assertEquals(
            List.of(
                new Adjuntos.Entrada("primero.pdf", servicio.url(primero)),
                new Adjuntos.Entrada("segundo.pdf", servicio.url(segundo))
            ),
            adjuntos.todos(permiso, "archivo")
        );
        assertEquals(List.of(), adjuntos.todos(itv, "otra"));
        assertEquals(List.of(), adjuntos.todos(null, "archivo"));
    }

    @Test
    void adjuntosSinEntidadesNoConsulta(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        Adjuntos adjuntos = servicio.adjuntos("archivo", null, null);

        assertNull(adjuntos.url(Entidades.conId(new Permiso()), "archivo"));
        verifyNoInteractions(servicio.adjuntoRepositorio);
    }

    @Test
    void adjuntarGuardaElContenidoYVinculaElArchivo(@TempDir Path dir)
        throws IOException {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());

        Archivo archivo = servicio.adjuntar(
            permiso,
            "archivo",
            subido("C:\\docs\\permiso.pdf", "%PDF-1.7\n")
        );

        assertEquals("permiso.pdf", archivo.getNombre());
        assertEquals("application/pdf", archivo.getTipoMime());
        assertEquals(9L, archivo.getTamano());
        verify(servicio.archivoRepositorio).insert(archivo);
        ArgumentCaptor<ArchivoAdjunto> adjunto = ArgumentCaptor.forClass(
            ArchivoAdjunto.class
        );
        verify(servicio.adjuntoRepositorio).insert(adjunto.capture());
        assertEquals("Permiso", adjunto.getValue().getTipoEntidad());
        assertEquals(permiso.getId(), adjunto.getValue().getEntidadId());
        assertEquals("archivo", adjunto.getValue().getNombre());
        assertEquals(archivo, adjunto.getValue().getArchivo());
        try (InputStream contenido = servicio.abrir(archivo)) {
            assertEquals("%PDF-1.7\n", new String(contenido.readAllBytes()));
        }
    }

    @Test
    void adjuntarConfirmadoConservaElContenido(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        Archivo archivo = servicio.adjuntar(
            Entidades.conId(new Permiso()),
            "archivo",
            subido("permiso.pdf", "%PDF-1.7\n")
        );

        alTerminar(servicio, Status.STATUS_COMMITTED);
        assertTrue(
            Files.exists(servicio.almacenamiento.ruta(archivo.getClave()))
        );
    }

    @Test
    void adjuntarConRollbackBorraElContenido(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        Archivo archivo = servicio.adjuntar(
            Entidades.conId(new Permiso()),
            "archivo",
            subido("permiso.pdf", "%PDF-1.7\n")
        );

        alTerminar(servicio, Status.STATUS_ROLLEDBACK);
        assertFalse(
            Files.exists(servicio.almacenamiento.ruta(archivo.getClave()))
        );
    }

    @Test
    void siFallaElInsertElContenidoSeBorraConElRollback(@TempDir Path dir)
        throws IOException {
        ArchivoServicio servicio = servicio(dir);
        doThrow(new IllegalStateException("base caida"))
            .when(servicio.archivoRepositorio)
            .insert(any(Archivo.class));

        assertThrows(IllegalStateException.class, () ->
            servicio.adjuntar(
                Entidades.conId(new Permiso()),
                "archivo",
                subido("permiso.pdf", "%PDF-1.7\n")
            )
        );

        alTerminar(servicio, Status.STATUS_ROLLEDBACK);
        try (var archivos = Files.walk(dir)) {
            assertEquals(
                0,
                archivos.filter(Files::isRegularFile).count(),
                "quedo contenido huerfano en disco"
            );
        }
    }

    @Test
    void adjuntarSinContenidoSeRechaza(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());

        ValidacionNegocioException sinSubido = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.adjuntar(permiso, "archivo", null)
        );
        ValidacionNegocioException sinContenido = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.adjuntar(
                    permiso,
                    "archivo",
                    new ArchivoSubido("a.pdf", null)
                )
        );

        assertEquals(CodigoError.ARCHIVO_SIN_CONTENIDO, sinSubido.codigo());
        assertEquals(CodigoError.ARCHIVO_SIN_CONTENIDO, sinContenido.codigo());
        verifyNoInteractions(
            servicio.archivoRepositorio,
            servicio.adjuntoRepositorio,
            servicio.transacciones
        );
    }

    @Test
    void adjuntarAUnaEntidadNoPersistidaSeRechaza(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);

        ValidacionNegocioException sinId = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.adjuntar(
                    new Permiso(),
                    "archivo",
                    subido("a.pdf", "x")
                )
        );
        ValidacionNegocioException nula = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.adjuntar(null, "archivo", subido("a.pdf", "x"))
        );

        assertEquals(CodigoError.ADJUNTO_INVALIDO, sinId.codigo());
        assertEquals(CodigoError.ADJUNTO_INVALIDO, nula.codigo());
        verifyNoInteractions(servicio.transacciones);
    }

    @Test
    void sinNombreDeRelacionSeRechaza(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        UUID id = UUID.randomUUID();

        for (String nombre : new String[] { null, "", "  " }) {
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.adjuntar(permiso, nombre, subido("a.pdf", "x"))
            );
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.reemplazar(permiso, nombre, subido("a.pdf", "x"))
            );
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.listar(permiso, nombre)
            );
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.adjuntos(nombre, permiso)
            );
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.quitar(permiso, nombre, id)
            );
            assertThrows(ValidacionNegocioException.class, () ->
                servicio.eliminar(permiso, nombre, id)
            );
        }
        verifyNoInteractions(
            servicio.archivoRepositorio,
            servicio.adjuntoRepositorio,
            servicio.transacciones
        );
    }

    @Test
    void reemplazarEliminaElArchivoAnteriorYAdjuntaElNuevo(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo anterior = guardado(servicio);
        ArchivoAdjunto vinculoAnterior = vinculo(permiso, anterior);
        when(
            servicio.adjuntoRepositorio.deRelacion(
                "Permiso",
                permiso.getId(),
                "archivo"
            )
        ).thenReturn(List.of(vinculoAnterior));
        when(servicio.archivoRepositorio.findById(anterior.getId())).thenReturn(
            Optional.of(anterior)
        );

        Archivo nuevo = servicio.reemplazar(
            permiso,
            "archivo",
            subido("nuevo.pdf", "%PDF-1.7\n")
        );

        verify(servicio.adjuntoRepositorio).deleteAll(List.of(vinculoAnterior));
        verify(servicio.archivoRepositorio).delete(anterior);
        verify(servicio.archivoRepositorio).insert(nuevo);
        alTerminarTodas(servicio, Status.STATUS_COMMITTED);
        assertFalse(
            Files.exists(servicio.almacenamiento.ruta(anterior.getClave()))
        );
        assertTrue(
            Files.exists(servicio.almacenamiento.ruta(nuevo.getClave()))
        );
    }

    @Test
    void reemplazarConRollbackConservaElAnteriorYBorraElNuevo(
        @TempDir Path dir
    ) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo anterior = guardado(servicio);
        when(
            servicio.adjuntoRepositorio.deRelacion(
                "Permiso",
                permiso.getId(),
                "archivo"
            )
        ).thenReturn(List.of(vinculo(permiso, anterior)));
        when(servicio.archivoRepositorio.findById(anterior.getId())).thenReturn(
            Optional.of(anterior)
        );

        Archivo nuevo = servicio.reemplazar(
            permiso,
            "archivo",
            subido("nuevo.pdf", "%PDF-1.7\n")
        );

        alTerminarTodas(servicio, Status.STATUS_ROLLEDBACK);
        assertTrue(
            Files.exists(servicio.almacenamiento.ruta(anterior.getClave()))
        );
        assertFalse(
            Files.exists(servicio.almacenamiento.ruta(nuevo.getClave()))
        );
    }

    @Test
    void reemplazarNoBorraUnArchivoQueSigueAdjuntoAOtraEntidad(
        @TempDir Path dir
    ) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo compartido = guardado(servicio);
        when(
            servicio.adjuntoRepositorio.deRelacion(
                "Permiso",
                permiso.getId(),
                "archivo"
            )
        ).thenReturn(List.of(vinculo(permiso, compartido)));
        when(
            servicio.adjuntoRepositorio.referencias(compartido.getId())
        ).thenReturn(1L);

        servicio.reemplazar(permiso, "archivo", subido("nuevo.pdf", "x"));

        verify(servicio.archivoRepositorio, never()).delete(any());
    }

    @Test
    void listarYObtenerDevuelvenLosArchivosDeLaRelacion(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo primero = archivo("primero.pdf");
        Archivo segundo = archivo("segundo.pdf");
        when(
            servicio.adjuntoRepositorio.archivos(
                "Permiso",
                permiso.getId(),
                "archivo"
            )
        ).thenReturn(List.of(primero, segundo));

        assertEquals(
            List.of(primero, segundo),
            servicio.listar(permiso, "archivo")
        );
        assertEquals(
            primero,
            servicio.obtener(permiso, "archivo").orElseThrow()
        );
        assertTrue(servicio.obtener(permiso, "otra").isEmpty());
    }

    @Test
    void quitarBorraElVinculoPeroNoElArchivo(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo archivo = guardado(servicio);
        ArchivoAdjunto vinculo = vinculo(permiso, archivo);
        when(
            servicio.adjuntoRepositorio.vinculo(
                "Permiso",
                permiso.getId(),
                "archivo",
                archivo.getId()
            )
        ).thenReturn(Optional.of(vinculo));

        servicio.quitar(permiso, "archivo", archivo.getId());

        verify(servicio.adjuntoRepositorio).delete(vinculo);
        verify(servicio.archivoRepositorio, never()).delete(any());
        verifyNoInteractions(servicio.transacciones);
    }

    @Test
    void quitarOEliminarUnArchivoNoAdjuntoDa404(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        UUID ajeno = UUID.randomUUID();
        when(
            servicio.adjuntoRepositorio.vinculo(
                "Permiso",
                permiso.getId(),
                "archivo",
                ajeno
            )
        ).thenReturn(Optional.empty());

        RecursoNoEncontradoException alQuitar = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.quitar(permiso, "archivo", ajeno)
        );
        RecursoNoEncontradoException alEliminar = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.eliminar(permiso, "archivo", ajeno)
        );

        assertEquals(CodigoError.ARCHIVO_NO_ENCONTRADO, alQuitar.codigo());
        assertEquals(CodigoError.ARCHIVO_NO_ENCONTRADO, alEliminar.codigo());
        verify(servicio.adjuntoRepositorio, never()).delete(any());
        verify(servicio.adjuntoRepositorio, never()).deleteAll(any());
    }

    @Test
    void eliminarBorraElVinculoYElArchivoAlConfirmar(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo archivo = guardado(servicio);
        ArchivoAdjunto vinculo = vinculo(permiso, archivo);
        when(
            servicio.adjuntoRepositorio.vinculo(
                "Permiso",
                permiso.getId(),
                "archivo",
                archivo.getId()
            )
        ).thenReturn(Optional.of(vinculo));
        when(servicio.archivoRepositorio.findById(archivo.getId())).thenReturn(
            Optional.of(archivo)
        );

        servicio.eliminar(permiso, "archivo", archivo.getId());

        verify(servicio.adjuntoRepositorio).deleteAll(List.of(vinculo));
        verify(servicio.archivoRepositorio).delete(archivo);
        alTerminar(servicio, Status.STATUS_COMMITTED);
        assertFalse(
            Files.exists(servicio.almacenamiento.ruta(archivo.getClave()))
        );
    }

    @Test
    void eliminarTodosBorraCadaArchivoUnaSolaVez(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        Archivo compartido = guardado(servicio);
        Archivo propio = guardado(servicio);
        // El mismo archivo en dos relaciones de la entidad
        List<ArchivoAdjunto> vinculos = List.of(
            vinculo(permiso, compartido),
            vinculo(permiso, compartido),
            vinculo(permiso, propio)
        );
        when(
            servicio.adjuntoRepositorio.deEntidad("Permiso", permiso.getId())
        ).thenReturn(vinculos);
        when(
            servicio.archivoRepositorio.findById(compartido.getId())
        ).thenReturn(Optional.of(compartido));
        when(servicio.archivoRepositorio.findById(propio.getId())).thenReturn(
            Optional.of(propio)
        );

        servicio.eliminarTodos(permiso);

        verify(servicio.adjuntoRepositorio).deleteAll(vinculos);
        verify(servicio.archivoRepositorio, times(1)).delete(compartido);
        verify(servicio.archivoRepositorio, times(1)).delete(propio);
    }

    @Test
    void eliminarTodosDeUnaEntidadSinArchivosNoBorraNada(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Permiso permiso = Entidades.conId(new Permiso());
        when(
            servicio.adjuntoRepositorio.deEntidad("Permiso", permiso.getId())
        ).thenReturn(List.of());

        servicio.eliminarTodos(permiso);

        verify(servicio.adjuntoRepositorio, never()).deleteAll(any());
        verifyNoInteractions(servicio.archivoRepositorio);
    }

    @Test
    void abrirUnArchivoSinContenidoEnDiscoDa404(@TempDir Path dir) {
        ArchivoServicio servicio = servicio(dir);
        Archivo archivo = archivo("perdido.pdf");
        archivo.setClave(servicio.almacenamiento.generarClave());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.abrir(archivo)
        );
        assertEquals(CodigoError.ARCHIVO_NO_ENCONTRADO, e.codigo());
    }

    private static ArchivoSubido subido(String nombre, String contenido) {
        return new ArchivoSubido(
            nombre,
            new ByteArrayInputStream(contenido.getBytes())
        );
    }

    private static Archivo archivo(String nombre) {
        Archivo archivo = Entidades.conId(new Archivo());
        archivo.setNombre(nombre);
        return archivo;
    }

    private static ArchivoAdjunto vinculo(
        EntidadBase entidad,
        Archivo archivo
    ) {
        ArchivoAdjunto vinculo = new ArchivoAdjunto();
        vinculo.setTipoEntidad(entidad.getClass().getSimpleName());
        vinculo.setEntidadId(entidad.getId());
        vinculo.setNombre("archivo");
        vinculo.setArchivo(archivo);
        return vinculo;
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
        servicio.firma = FirmaArchivosTest.firma(FirmaArchivosTest.entorno());
        return servicio;
    }

    /** Archivo con contenido en disco. */
    private static Archivo guardado(ArchivoServicio servicio) {
        Archivo archivo = Entidades.conId(new Archivo());
        archivo.setClave(servicio.almacenamiento.generarClave());
        archivo.setNombre("permiso.pdf");
        archivo.setTipoMime("application/pdf");
        archivo.setTamano(
            servicio.almacenamiento.guardar(
                archivo.getClave(),
                new ByteArrayInputStream(new byte[] { 1, 2, 3 })
            )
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

    /** Termina la transaccion ejecutando todos los callbacks registrados. */
    private static void alTerminarTodas(ArchivoServicio servicio, int estado) {
        ArgumentCaptor<Synchronization> sincronizacion =
            ArgumentCaptor.forClass(Synchronization.class);
        verify(
            servicio.transacciones,
            atLeastOnce()
        ).registerInterposedSynchronization(sincronizacion.capture());
        sincronizacion.getAllValues().forEach(s -> s.afterCompletion(estado));
    }
}
