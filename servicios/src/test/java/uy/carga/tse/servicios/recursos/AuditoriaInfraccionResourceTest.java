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
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.FiltroAuditoriaParams;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;
import uy.carga.tse.logica.infraccion.AuditoriaInfraccionServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class AuditoriaInfraccionResourceTest {

    private final AuditoriaInfraccionResource recurso =
        new AuditoriaInfraccionResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.auditoriaServicio = mock(
            AuditoriaInfraccionServicioLocal.class
        );
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaElFiltro() {
        FiltroAuditoriaParams filtro = new FiltroAuditoriaParams();
        ResumenAuditoriaInfraccionDto a = mock(
            ResumenAuditoriaInfraccionDto.class
        );
        when(recurso.auditoriaServicio.listar(eq(filtro), any())).thenReturn(
            Recursos.pagina(List.of(a))
        );

        assertEquals(
            List.of(a),
            recurso.listar(filtro, Recursos.params()).contenido()
        );
    }

    @Test
    void listarTieneOrdenFijo() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                new FiltroAuditoriaParams(),
                Recursos.params("fecha")
            )
        );
        verifyNoInteractions(recurso.auditoriaServicio);
    }

    @Test
    void obtenerDelega() {
        UUID id = UUID.randomUUID();
        DetalleAuditoriaInfraccionDto detalle = mock(
            DetalleAuditoriaInfraccionDto.class
        );
        when(recurso.auditoriaServicio.obtener(id)).thenReturn(detalle);

        assertSame(detalle, recurso.obtener(id));
    }
}
