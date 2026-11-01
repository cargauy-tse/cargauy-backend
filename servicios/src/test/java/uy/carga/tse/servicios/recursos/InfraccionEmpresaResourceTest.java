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
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class InfraccionEmpresaResourceTest {

    private static final UUID EMPRESA = UUID.randomUUID();

    private final InfraccionEmpresaResource recurso =
        new InfraccionEmpresaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.infraccionServicio = mock(InfraccionServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLaEmpresa() {
        ResumenInfraccionDto i = mock(ResumenInfraccionDto.class);
        when(
            recurso.infraccionServicio.listarDeEmpresa(eq(EMPRESA), any())
        ).thenReturn(Recursos.pagina(List.of(i)));

        assertEquals(
            List.of(i),
            recurso.listar(EMPRESA, Recursos.params()).contenido()
        );
    }

    @Test
    void listarTieneOrdenFijo() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(EMPRESA, Recursos.params("estado"))
        );
        verifyNoInteractions(recurso.infraccionServicio);
    }
}
