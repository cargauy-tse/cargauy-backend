package uy.carga.tse.logica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.ejb.SessionContext;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.security.Principal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.datatypes.permiso.ReemplazarPermisoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.ServicioArchivos;
import uy.carga.tse.logica.archivos.ServicioArchivos.ArchivoSubido;
import uy.carga.tse.logica.excepciones.EmpresaAjenaException;
import uy.carga.tse.logica.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.repositorios.EmpresaRepositorio;
import uy.carga.tse.logica.repositorios.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.repositorios.PermisoRepositorio;

class EmpresaServicioTest {

    private static final UUID USUARIO_ID = UUID.randomUUID();
    private static final ReemplazarPermisoDto DATOS =
        new ReemplazarPermisoDto("ABC123", "2027-12-31");
    private static final ArchivoSubido SUBIDO =
        new ArchivoSubido("permiso.pdf", new ByteArrayInputStream(new byte[0]));

    private final EmpresaServicio servicio = new EmpresaServicio();
    private final Empresa empresa = conId(new Empresa());

    @BeforeEach
    void preparar() {
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.permisoRepositorio = mock(PermisoRepositorio.class);
        servicio.encargadoRepositorio = mock(EncargadoEmpresaRepositorio.class);
        servicio.servicioArchivos = mock(ServicioArchivos.class);
        servicio.contexto = mock(SessionContext.class);

        Principal caller = () -> USUARIO_ID.toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(servicio.empresaRepositorio.findById(empresa.getId()))
            .thenReturn(Optional.of(empresa));
        when(servicio.permisoRepositorio.insert(any()))
            .thenAnswer(i -> conId(i.getArgument(0)));
        when(servicio.permisoRepositorio.update(any()))
            .thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void creaElPermisoSiNoTiene() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");

        DetallePermisoDto detalle = servicio.reemplazarPermiso(empresa.getId(), DATOS, SUBIDO);

        assertEquals("ABC123", detalle.codigoValidacion());
        assertEquals(LocalDate.of(2027, 12, 31), detalle.fechaVencimiento());
        assertEquals("permiso.pdf", detalle.nombreArchivo());
        verify(servicio.permisoRepositorio).insert(any());
        verify(servicio.permisoRepositorio, never()).update(any());
    }

    @Test
    void reemplazaElPermisoExistente() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        Permiso existente = conId(new Permiso());
        existente.setEmpresa(empresa);
        when(servicio.permisoRepositorio.deEmpresa(empresa)).thenReturn(Optional.of(existente));

        DetallePermisoDto detalle = servicio.reemplazarPermiso(empresa.getId(), DATOS, SUBIDO);

        assertEquals(existente.getId(), detalle.id());
        assertEquals("ABC123", existente.getCodigoValidacion());
        verify(servicio.permisoRepositorio).update(existente);
        verify(servicio.permisoRepositorio, never()).insert(any());
        verify(servicio.servicioArchivos).reemplazar(existente, Permiso.ADJUNTO_ARCHIVO, SUBIDO);
    }

    @Test
    void rechazaArchivosQueNoSonPdf() {
        comoEncargado(true);
        archivoSubidoDeTipo("image/png");

        assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.reemplazarPermiso(empresa.getId(), DATOS, SUBIDO)
        );
    }

    @Test
    void rechazaAlEncargadoDeOtraEmpresa() {
        comoEncargado(false);

        assertThrows(
            EmpresaAjenaException.class,
            () -> servicio.reemplazarPermiso(empresa.getId(), DATOS, SUBIDO)
        );
        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.permisoRepositorio, never()).insert(any());
    }

    @Test
    void rechazaOtrosRoles() {
        when(servicio.contexto.isCallerInRole(anyString())).thenReturn(false);
        when(servicio.contexto.isCallerInRole(Roles.ADMINISTRADOR)).thenReturn(true);

        assertThrows(
            EmpresaAjenaException.class,
            () -> servicio.reemplazarPermiso(empresa.getId(), DATOS, SUBIDO)
        );
        verifyNoInteractions(servicio.servicioArchivos, servicio.encargadoRepositorio);
    }

    @Test
    void eliminarEmpresaBorraSuPermisoYArchivos() {
        Permiso permiso = conId(new Permiso());
        when(servicio.permisoRepositorio.deEmpresa(empresa)).thenReturn(Optional.of(permiso));

        servicio.eliminarEmpresa(empresa.getId());

        verify(servicio.servicioArchivos).eliminarTodos(permiso);
        verify(servicio.permisoRepositorio).delete(permiso);
        verify(servicio.empresaRepositorio).delete(empresa);
    }

    private void comoEncargado(boolean gestiona) {
        when(servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)).thenReturn(true);
        when(servicio.encargadoRepositorio.gestiona(USUARIO_ID, empresa.getId())).thenReturn(gestiona);
    }

    private void archivoSubidoDeTipo(String tipoMime) {
        when(servicio.servicioArchivos.reemplazar(any(), anyString(), any()))
            .thenAnswer(i -> {
                Archivo archivo = new Archivo();
                archivo.setNombre(((ArchivoSubido) i.getArgument(2)).nombre());
                archivo.setTipoMime(tipoMime);
                return archivo;
            });
    }

    /** El id lo genera Hibernate y no tiene setter. */
    private static <T extends EntidadBase> T conId(T entidad) {
        try {
            Field id = EntidadBase.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(entidad, UUID.randomUUID());
            return entidad;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
