package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.data.Sort;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.vehiculo.FiltroVehiculoParams;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.logica.vehiculo.VehiculoServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class VehiculoEmpresaResourceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final VehiculoEmpresaResource recurso =
        new VehiculoEmpresaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.vehiculoServicio = mock(VehiculoServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLaEmpresaLaBusquedaYElOrden() {
        FiltroVehiculoParams filtro = new FiltroVehiculoParams();
        filtro.setSearch("SBA");
        ResumenVehiculoDto v = mock(ResumenVehiculoDto.class);
        when(
            recurso.vehiculoServicio.listarPorEmpresa(
                eq(EMPRESA),
                eq("SBA"),
                any(),
                eq(List.of(Sort.desc("capacidad")))
            )
        ).thenReturn(Recursos.pagina(List.of(v)));

        assertEquals(
            List.of(v),
            recurso
                .listar(EMPRESA, Recursos.params("capacidad,desc"), filtro)
                .contenido()
        );
    }

    @Test
    void listarUsaLosCamposOrdenablesDeLosVehiculos() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                EMPRESA,
                Recursos.params("empresaId"),
                new FiltroVehiculoParams()
            )
        );
    }
}
