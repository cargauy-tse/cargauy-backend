package uy.carga.tse.logica.vehiculo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.ejb.SessionContext;
import java.io.ByteArrayInputStream;
import java.security.Principal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarItvDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarPncDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;

class VehiculoServicioTest {

    private static final UUID USUARIO_ID = UUID.randomUUID();
    private static final ReemplazarItvDto DATOS_ITV = new ReemplazarItvDto(
        "2027-12-31"
    );
    private static final ReemplazarPncDto DATOS_PNC = new ReemplazarPncDto(
        " PNC-123 ",
        "2028-06-30"
    );
    private static final ArchivoSubido SUBIDO = new ArchivoSubido(
        "documento.pdf",
        new ByteArrayInputStream(new byte[0])
    );

    private static final String URL_ARCHIVO =
        "http://localhost:8080/api/archivos/firmado";

    private final VehiculoServicio servicio = new VehiculoServicio();
    private final Empresa empresa = conId(new Empresa());
    private final Vehiculo vehiculo = conId(new Vehiculo());

    @BeforeEach
    void preparar() {
        vehiculo.setEmpresa(empresa);
        servicio.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.itvRepositorio = mock(ItvRepositorio.class);
        servicio.pncRepositorio = mock(PncRepositorio.class);
        servicio.encargadoRepositorio = mock(EncargadoEmpresaRepositorio.class);
        servicio.servicioArchivos = mock(ArchivoServicioLocal.class);
        servicio.contexto = mock(SessionContext.class);

        Principal caller = () -> USUARIO_ID.toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(
            servicio.vehiculoRepositorio.findById(vehiculo.getId())
        ).thenReturn(Optional.of(vehiculo));
        when(servicio.itvRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.itvRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
        when(servicio.pncRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.pncRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
    }

    @Test
    void creaLaItvSiNoTiene() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");

        DetalleItvDto detalle = servicio.reemplazarItv(
            vehiculo.getId(),
            DATOS_ITV,
            SUBIDO
        );

        assertEquals(LocalDate.of(2027, 12, 31), detalle.fechaVencimiento());
        assertEquals("documento.pdf", detalle.nombreArchivo());
        assertEquals(URL_ARCHIVO, detalle.urlArchivo());
        verify(servicio.itvRepositorio).insert(any());
        verify(servicio.itvRepositorio, never()).update(any());
    }

    @Test
    void reemplazaLaPncExistente() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        PermisoNacionalDeCirculacion existente = conId(
            new PermisoNacionalDeCirculacion()
        );
        existente.setVehiculo(vehiculo);
        when(servicio.pncRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(existente)
        );

        DetallePncDto detalle = servicio.reemplazarPnc(
            vehiculo.getId(),
            DATOS_PNC,
            SUBIDO
        );

        assertEquals(existente.getId(), detalle.id());
        assertEquals("PNC-123", detalle.numero());
        assertEquals(LocalDate.of(2028, 6, 30), detalle.fechaVencimiento());
        verify(servicio.pncRepositorio).update(existente);
        verify(servicio.pncRepositorio, never()).insert(any());
        verify(servicio.servicioArchivos).reemplazar(
            existente,
            PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO,
            SUBIDO
        );
    }

    @Test
    void rechazaArchivosQueNoSonPdf() {
        comoEncargado(true);
        archivoSubidoDeTipo("image/png");

        assertThrows(ValidacionNegocioException.class, () ->
            servicio.reemplazarItv(vehiculo.getId(), DATOS_ITV, SUBIDO)
        );
        assertThrows(ValidacionNegocioException.class, () ->
            servicio.reemplazarPnc(vehiculo.getId(), DATOS_PNC, SUBIDO)
        );
    }

    @Test
    void respondeNoEncontradoAlEncargadoDeOtraEmpresa() {
        comoEncargado(false);

        RecursoNoEncontradoException itv = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.reemplazarItv(vehiculo.getId(), DATOS_ITV, SUBIDO)
        );
        RecursoNoEncontradoException pnc = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.reemplazarPnc(vehiculo.getId(), DATOS_PNC, SUBIDO)
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, itv.codigo());
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, pnc.codigo());
        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.itvRepositorio, never()).insert(any());
        verify(servicio.pncRepositorio, never()).insert(any());
    }

    @Test
    void respondeNoEncontradoAOtrosRoles() {
        when(servicio.contexto.isCallerInRole(anyString())).thenReturn(false);
        when(servicio.contexto.isCallerInRole(Roles.ADMINISTRADOR)).thenReturn(
            true
        );

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.reemplazarItv(vehiculo.getId(), DATOS_ITV, SUBIDO)
        );
        verifyNoInteractions(
            servicio.servicioArchivos,
            servicio.encargadoRepositorio
        );
    }

    @Test
    void obtenerIncluyeItvYPncConSusUrls() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        when(servicio.itvRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(itv)
        );
        conArchivo(itv, InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO, "itv.pdf");
        PermisoNacionalDeCirculacion pnc = conId(
            new PermisoNacionalDeCirculacion()
        );
        pnc.setNumero("PNC-123");
        when(servicio.pncRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(pnc)
        );
        conArchivo(
            pnc,
            PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO,
            "pnc.pdf"
        );

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(itv.getId(), detalle.itv().id());
        assertEquals("itv.pdf", detalle.itv().nombreArchivo());
        assertEquals(URL_ARCHIVO + "/itv.pdf", detalle.itv().urlArchivo());
        assertEquals(pnc.getId(), detalle.pnc().id());
        assertEquals("PNC-123", detalle.pnc().numero());
        assertEquals("pnc.pdf", detalle.pnc().nombreArchivo());
        assertEquals(URL_ARCHIVO + "/pnc.pdf", detalle.pnc().urlArchivo());
    }

    @Test
    void obtenerSinItvNiPncNoLosIncluye() {
        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertNull(detalle.itv());
        assertNull(detalle.pnc());
        verifyNoInteractions(servicio.servicioArchivos);
    }

    @Test
    void obtenerItvSinArchivoNoTieneUrl() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        when(servicio.itvRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(itv)
        );

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(itv.getId(), detalle.itv().id());
        assertNull(detalle.itv().nombreArchivo());
        assertNull(detalle.itv().urlArchivo());
        verify(servicio.servicioArchivos, never()).url(any());
    }

    @Test
    void eliminarVehiculoBorraItvPncYArchivos() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        PermisoNacionalDeCirculacion pnc = conId(
            new PermisoNacionalDeCirculacion()
        );
        when(servicio.itvRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(itv)
        );
        when(servicio.pncRepositorio.deVehiculo(vehiculo)).thenReturn(
            Optional.of(pnc)
        );

        servicio.eliminarVehiculo(vehiculo.getId());

        verify(servicio.servicioArchivos).eliminarTodos(itv);
        verify(servicio.itvRepositorio).delete(itv);
        verify(servicio.servicioArchivos).eliminarTodos(pnc);
        verify(servicio.pncRepositorio).delete(pnc);
        verify(servicio.vehiculoRepositorio).delete(vehiculo);
    }

    /** Adjunta al documento un archivo con URL propia. */
    private void conArchivo(
        EntidadBase documento,
        String adjunto,
        String nombre
    ) {
        Archivo archivo = conId(new Archivo());
        archivo.setNombre(nombre);
        when(servicio.servicioArchivos.obtener(documento, adjunto)).thenReturn(
            Optional.of(archivo)
        );
        when(servicio.servicioArchivos.url(archivo)).thenReturn(
            URL_ARCHIVO + "/" + nombre
        );
    }

    private void comoEncargado(boolean gestiona) {
        when(
            servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)
        ).thenReturn(true);
        when(
            servicio.encargadoRepositorio.gestiona(USUARIO_ID, empresa.getId())
        ).thenReturn(gestiona);
    }

    private void archivoSubidoDeTipo(String tipoMime) {
        when(
            servicio.servicioArchivos.reemplazar(any(), anyString(), any())
        ).thenAnswer(i -> {
            Archivo archivo = new Archivo();
            archivo.setNombre(((ArchivoSubido) i.getArgument(2)).nombre());
            archivo.setTipoMime(tipoMime);
            return archivo;
        });
        when(servicio.servicioArchivos.url(any())).thenReturn(URL_ARCHIVO);
    }
}
