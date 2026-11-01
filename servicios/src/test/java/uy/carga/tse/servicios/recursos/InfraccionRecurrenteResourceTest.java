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
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;
import uy.carga.tse.logica.infraccion.InfraccionRecurrenteServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class InfraccionRecurrenteResourceTest {

    private final InfraccionRecurrenteResource recurso =
        new InfraccionRecurrenteResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.infraccionRecurrenteServicio = mock(
            InfraccionRecurrenteServicioLocal.class
        );
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaLosFiltros() {
        UUID empresa = UUID.randomUUID();
        ResumenInfraccionRecurrenteDto r = mock(
            ResumenInfraccionRecurrenteDto.class
        );
        when(
            recurso.infraccionRecurrenteServicio.listar(
                eq("EXCESO_PESO"),
                eq(empresa),
                any()
            )
        ).thenReturn(Recursos.pagina(List.of(r)));

        assertEquals(
            List.of(r),
            recurso
                .listar("EXCESO_PESO", empresa, Recursos.params())
                .contenido()
        );
    }

    @Test
    void listarTieneOrdenFijo() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(null, null, Recursos.params("tipo"))
        );
        verifyNoInteractions(recurso.infraccionRecurrenteServicio);
    }
}
