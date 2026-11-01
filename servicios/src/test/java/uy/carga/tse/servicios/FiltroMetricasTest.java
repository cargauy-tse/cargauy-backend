package uy.carga.tse.servicios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.metricas.MedicionDto;
import uy.carga.tse.logica.metricas.RegistroMetricas;

class FiltroMetricasTest {

    private final FiltroMetricas filtro = new FiltroMetricas();
    private final ContainerRequestContext request = mock(
        ContainerRequestContext.class
    );
    private final ContainerResponseContext response = mock(
        ContainerResponseContext.class
    );

    @BeforeEach
    void preparar() {
        filtro.registro = new RegistroMetricas();
    }

    private MedicionDto api() {
        return filtro.registro.fotos().get(RegistroMetricas.API);
    }

    @Test
    void marcaElInicioDeLaRequest() {
        filtro.filter(request);

        verify(request).setProperty(eq(FiltroMetricas.INICIO), anyLong());
    }

    @Test
    void cuentaLaRequestConSuLatencia() {
        when(request.getProperty(FiltroMetricas.INICIO)).thenReturn(
            System.nanoTime()
        );
        when(response.getStatus()).thenReturn(200);

        filtro.filter(request, response);

        assertEquals(1, api().procesados());
        assertEquals(1, api().latenciaMs().muestras());
        assertTrue(api().errores().isEmpty());
    }

    @Test
    void cuentaLosErroresPorCodigo() {
        when(request.getProperty(FiltroMetricas.INICIO)).thenReturn(
            System.nanoTime()
        );
        when(response.getStatus()).thenReturn(404, 404, 503);

        filtro.filter(request, response);
        filtro.filter(request, response);
        filtro.filter(request, response);

        assertEquals(Map.of("HTTP 404", 2L, "HTTP 503", 1L), api().errores());
    }

    @Test
    void sinInicioNoCuenta() {
        // Preflight: CorsFilter la corto antes del filtro de request
        filtro.filter(request, response);

        assertEquals(null, api());
    }
}
