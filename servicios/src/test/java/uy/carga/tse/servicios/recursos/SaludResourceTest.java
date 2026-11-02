package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.metricas.MetricasDto;
import uy.carga.tse.datatypes.metricas.SaludDto;
import uy.carga.tse.logica.metricas.MetricasServicioLocal;
import uy.carga.tse.logica.metricas.SaludServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class SaludResourceTest {

    private final SaludResource recurso = new SaludResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.saludServicio = mock(SaludServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void liveNoMiraLasDependencias() {
        assertTrue(recurso.live().arriba());
        verifyNoInteractions(recurso.saludServicio);
    }

    @Test
    void readyConTodoArribaDa200() {
        SaludDto salud = new SaludDto(SaludDto.UP, Map.of("mongo", "UP"));
        when(recurso.saludServicio.verificar()).thenReturn(salud);

        Response respuesta = recurso.ready();

        assertEquals(200, respuesta.getStatus());
        assertSame(salud, respuesta.getEntity());
    }

    @Test
    void readyConAlgoCaidoDa503() {
        when(recurso.saludServicio.verificar()).thenReturn(
            new SaludDto(SaludDto.DOWN, Map.of("mongo", "DOWN"))
        );

        assertEquals(503, recurso.ready().getStatus());
    }

    @Test
    void metricasDelega() {
        MetricasResource metricas = new MetricasResource();
        metricas.metricasServicio = mock(MetricasServicioLocal.class);
        MetricasDto dto = new MetricasDto(null, null, null);
        when(metricas.metricasServicio.obtener()).thenReturn(dto);

        assertSame(dto, metricas.obtener());
    }
}
