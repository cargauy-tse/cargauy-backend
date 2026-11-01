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
import uy.carga.tse.datatypes.encargado.DetalleEncargadoDto;
import uy.carga.tse.datatypes.encargado.FiltroEncargadoParams;
import uy.carga.tse.datatypes.encargado.ResumenEncargadoDto;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class EncargadoEmpresaResourceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final EncargadoEmpresaResource recurso =
        new EncargadoEmpresaResource();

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
        FiltroEncargadoParams filtro = new FiltroEncargadoParams();
        filtro.setSearch("ana");
        ResumenEncargadoDto e = mock(ResumenEncargadoDto.class);
        when(
            recurso.usuarioServicio.listarEncargadosDeEmpresa(
                eq(EMPRESA),
                eq("ana"),
                any(),
                eq(List.of(Sort.asc("ci")))
            )
        ).thenReturn(Recursos.pagina(List.of(e)));

        assertEquals(
            List.of(e),
            recurso.listar(EMPRESA, Recursos.params("ci"), filtro).contenido()
        );
    }

    @Test
    void listarNoOrdenaPorEmail() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                EMPRESA,
                Recursos.params("email"),
                new FiltroEncargadoParams()
            )
        );
    }

    @Test
    void obtenerDelega() {
        UUID encargado = UUID.randomUUID();
        DetalleEncargadoDto detalle = mock(DetalleEncargadoDto.class);
        when(
            recurso.usuarioServicio.obtenerEncargadoDeEmpresa(
                EMPRESA,
                encargado
            )
        ).thenReturn(detalle);

        assertSame(detalle, recurso.obtener(EMPRESA, encargado));
    }
}
