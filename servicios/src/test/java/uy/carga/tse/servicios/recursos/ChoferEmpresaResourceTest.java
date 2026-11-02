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
import uy.carga.tse.datatypes.chofer.DetalleChoferDto;
import uy.carga.tse.datatypes.chofer.FiltroChoferParams;
import uy.carga.tse.datatypes.chofer.ResumenChoferDto;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class ChoferEmpresaResourceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final ChoferEmpresaResource recurso = new ChoferEmpresaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.usuarioServicio = mock(UsuarioServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLaBusquedaYElOrden() {
        FiltroChoferParams filtro = new FiltroChoferParams();
        filtro.setSearch("perez");
        ResumenChoferDto c = mock(ResumenChoferDto.class);
        when(
            recurso.usuarioServicio.listarChoferesDeEmpresa(
                eq(EMPRESA),
                eq("perez"),
                any(),
                eq(List.of(Sort.desc("apellido")))
            )
        ).thenReturn(Recursos.pagina(List.of(c)));

        assertEquals(
            List.of(c),
            recurso
                .listar(EMPRESA, Recursos.params("apellido,desc"), filtro)
                .contenido()
        );
    }

    @Test
    void listarNoOrdenaPorCamposNoPermitidos() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                EMPRESA,
                Recursos.params("licencia"),
                new FiltroChoferParams()
            )
        );
    }

    @Test
    void obtenerDelega() {
        UUID chofer = UUID.randomUUID();
        DetalleChoferDto detalle = mock(DetalleChoferDto.class);
        when(
            recurso.usuarioServicio.obtenerChoferDeEmpresa(EMPRESA, chofer)
        ).thenReturn(detalle);

        assertSame(detalle, recurso.obtener(EMPRESA, chofer));
    }
}
