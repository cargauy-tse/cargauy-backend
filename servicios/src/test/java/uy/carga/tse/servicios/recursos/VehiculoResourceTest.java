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
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.FiltroPesajesParams;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajesVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarItvDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarPncDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.vehiculo.VehiculoServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class VehiculoResourceTest {

    private static final UUID ID = UUID.randomUUID();

    private final VehiculoResource recurso = new VehiculoResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.vehiculoServicio = mock(VehiculoServicioLocal.class);
        recurso.uriInfo = Recursos.uriInfo("/vehiculos");
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private static EntityPart archivo(String nombre, InputStream contenido) {
        EntityPart archivo = mock(EntityPart.class);
        when(archivo.getFileName()).thenReturn(Optional.ofNullable(nombre));
        when(archivo.getContent()).thenReturn(contenido);
        return archivo;
    }

    @Test
    void listarPasaElOrden() {
        ResumenVehiculoDto vehiculo = mock(ResumenVehiculoDto.class);
        when(
            recurso.vehiculoServicio.listar(
                any(),
                eq(List.of(Sort.asc("matricula")))
            )
        ).thenReturn(Recursos.pagina(List.of(vehiculo)));

        assertEquals(
            List.of(vehiculo),
            recurso.listar(Recursos.params("matricula,asc")).contenido()
        );
    }

    @Test
    void listarNoOrdenaPorLaEmpresa() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(Recursos.params("empresa"))
        );
    }

    @Test
    void pesajesDelegaEnLaLogica() {
        FiltroPesajesParams filtro = new FiltroPesajesParams();
        PesajesVehiculoDto pesajes = mock(PesajesVehiculoDto.class);
        when(recurso.vehiculoServicio.pesajes(filtro)).thenReturn(pesajes);

        assertSame(pesajes, recurso.pesajes(filtro));
    }

    @Test
    void crearResponde201ConLaUbicacion() {
        CrearVehiculoDto dto = mock(CrearVehiculoDto.class);
        DetalleVehiculoDto creado = mock(DetalleVehiculoDto.class);
        when(creado.id()).thenReturn(ID);
        when(recurso.vehiculoServicio.crearVehiculo(dto)).thenReturn(creado);

        Response r = recurso.crear(dto);

        assertEquals(201, r.getStatus());
        assertEquals(
            URI.create(Recursos.BASE + "/vehiculos/" + ID),
            r.getLocation()
        );
    }

    @Test
    void obtenerModificarYEliminar() {
        DetalleVehiculoDto detalle = mock(DetalleVehiculoDto.class);
        ModificarVehiculoDto dto = mock(ModificarVehiculoDto.class);
        when(recurso.vehiculoServicio.obtener(ID)).thenReturn(detalle);
        when(recurso.vehiculoServicio.modificarVehiculo(ID, dto)).thenReturn(
            detalle
        );

        assertSame(detalle, recurso.obtener(ID));
        assertSame(detalle, recurso.modificar(ID, dto));
        assertEquals(204, recurso.eliminar(ID).getStatus());
        verify(recurso.vehiculoServicio).eliminarVehiculo(ID);
    }

    @Test
    void reemplazarItvYPncPasanElArchivo() {
        InputStream contenido = new ByteArrayInputStream(new byte[] { 1 });
        ReemplazarItvDto itv = new ReemplazarItvDto("2027-01-01");
        ReemplazarPncDto pnc = mock(ReemplazarPncDto.class);
        DetalleItvDto detalleItv = mock(DetalleItvDto.class);
        DetallePncDto detallePnc = mock(DetallePncDto.class);
        when(
            recurso.vehiculoServicio.reemplazarItv(
                ID,
                itv,
                new ArchivoSubido("itv.pdf", contenido)
            )
        ).thenReturn(detalleItv);
        when(
            recurso.vehiculoServicio.reemplazarPnc(
                ID,
                pnc,
                new ArchivoSubido(null, contenido)
            )
        ).thenReturn(detallePnc);

        assertSame(
            detalleItv,
            recurso.reemplazarItv(ID, itv, archivo("itv.pdf", contenido))
        );
        assertSame(
            detallePnc,
            recurso.reemplazarPnc(ID, pnc, archivo(null, contenido))
        );
    }
}
