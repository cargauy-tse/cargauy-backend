package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.data.Sort;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.FiltroEmpresaParams;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.permiso.DatosPermisoDto;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.empresa.EmpresaServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class EmpresaResourceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID PERMISO_ID = UUID.randomUUID();

    private final EmpresaResource recurso = new EmpresaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.empresaServicio = mock(EmpresaServicioLocal.class);
        recurso.uriInfo = Recursos.uriInfo("/empresas");
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLosFiltrosYElOrden() {
        FiltroEmpresaParams filtro = new FiltroEmpresaParams();
        filtro.setSearch("transportes");
        filtro.setRubro(List.of("ALIMENTOS"));
        ResumenEmpresaDto empresa = mock(ResumenEmpresaDto.class);
        when(
            recurso.empresaServicio.listar(
                eq("transportes"),
                eq(List.of("ALIMENTOS")),
                any(),
                eq(List.of(Sort.desc("numero"), Sort.asc("nombre")))
            )
        ).thenReturn(Recursos.pagina(List.of(empresa)));

        assertEquals(
            List.of(empresa),
            recurso
                .listar(Recursos.params("numero,DESC", "nombre"), filtro)
                .contenido()
        );
    }

    @Test
    void listarRechazaUnaDireccionDeOrdenInvalida() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                Recursos.params("nombre,arriba"),
                new FiltroEmpresaParams()
            )
        );
    }

    @Test
    void lasConsultasDelegan() {
        List<ResumenEmpresaDto> todas = List.of(mock(ResumenEmpresaDto.class));
        DetalleEmpresaDto detalle = mock(DetalleEmpresaDto.class);
        when(recurso.empresaServicio.listarTodas(true)).thenReturn(todas);
        when(recurso.empresaServicio.listarMias()).thenReturn(todas);
        when(recurso.empresaServicio.obtener(ID)).thenReturn(detalle);

        assertSame(todas, recurso.listarTodas(true));
        assertSame(todas, recurso.listarMias());
        assertSame(detalle, recurso.obtener(ID));
    }

    @Test
    void crearResponde201ConLaUbicacion() {
        CrearEmpresaDto dto = mock(CrearEmpresaDto.class);
        DetalleEmpresaDto creada = mock(DetalleEmpresaDto.class);
        when(creada.id()).thenReturn(ID);
        when(recurso.empresaServicio.crearEmpresa(dto)).thenReturn(creada);

        Response r = recurso.crear(dto);

        assertEquals(201, r.getStatus());
        assertEquals(
            URI.create(Recursos.BASE + "/empresas/" + ID),
            r.getLocation()
        );
        assertSame(creada, r.getEntity());
    }

    @Test
    void modificarDelegaYEliminarResponde204() {
        ModificarEmpresaDto dto = mock(ModificarEmpresaDto.class);
        DetalleEmpresaDto detalle = mock(DetalleEmpresaDto.class);
        when(recurso.empresaServicio.modificarEmpresa(ID, dto)).thenReturn(
            detalle
        );

        assertSame(detalle, recurso.modificar(ID, dto));
        assertEquals(204, recurso.eliminar(ID).getStatus());
        verify(recurso.empresaServicio).eliminarEmpresa(ID);
    }

    @Test
    void crearPermisoResponde201ConLaUbicacionYElArchivoDelMultipart() {
        recurso.uriInfo = Recursos.uriInfo("/empresas/" + ID + "/permisos");
        DatosPermisoDto dto = new DatosPermisoDto("ABC", "2027-01-01");
        InputStream contenido = new ByteArrayInputStream(new byte[] { 1 });
        EntityPart archivo = archivo(contenido);
        DetallePermisoDto creado = mock(DetallePermisoDto.class);
        when(creado.id()).thenReturn(PERMISO_ID);
        when(
            recurso.empresaServicio.crearPermiso(eq(ID), eq(dto), any())
        ).thenReturn(creado);

        Response r = recurso.crearPermiso(ID, dto, archivo);

        assertEquals(201, r.getStatus());
        assertEquals(
            URI.create(
                Recursos.BASE + "/empresas/" + ID + "/permisos/" + PERMISO_ID
            ),
            r.getLocation()
        );
        assertSame(creado, r.getEntity());
        ArgumentCaptor<ArchivoSubido> subido = ArgumentCaptor.forClass(
            ArchivoSubido.class
        );
        verify(recurso.empresaServicio).crearPermiso(
            eq(ID),
            eq(dto),
            subido.capture()
        );
        assertEquals(
            new ArchivoSubido("permiso.pdf", contenido),
            subido.getValue()
        );
    }

    @Test
    void reemplazarPermisoPasaElArchivoDelMultipart() {
        DatosPermisoDto dto = new DatosPermisoDto("ABC", "2027-01-01");
        InputStream contenido = new ByteArrayInputStream(new byte[] { 1 });
        EntityPart archivo = archivo(contenido);
        DetallePermisoDto permiso = mock(DetallePermisoDto.class);
        when(
            recurso.empresaServicio.reemplazarPermiso(
                eq(ID),
                eq(PERMISO_ID),
                eq(dto),
                any()
            )
        ).thenReturn(permiso);

        assertSame(
            permiso,
            recurso.reemplazarPermiso(ID, PERMISO_ID, dto, archivo)
        );

        ArgumentCaptor<ArchivoSubido> subido = ArgumentCaptor.forClass(
            ArchivoSubido.class
        );
        verify(recurso.empresaServicio).reemplazarPermiso(
            eq(ID),
            eq(PERMISO_ID),
            eq(dto),
            subido.capture()
        );
        assertEquals(
            new ArchivoSubido("permiso.pdf", contenido),
            subido.getValue()
        );
    }

    @Test
    void eliminarPermisoDelegaYResponde204() {
        assertEquals(204, recurso.eliminarPermiso(ID, PERMISO_ID).getStatus());
        verify(recurso.empresaServicio).eliminarPermiso(ID, PERMISO_ID);
    }

    private static EntityPart archivo(InputStream contenido) {
        EntityPart archivo = mock(EntityPart.class);
        when(archivo.getFileName()).thenReturn(Optional.of("permiso.pdf"));
        when(archivo.getContent()).thenReturn(contenido);
        return archivo;
    }
}
