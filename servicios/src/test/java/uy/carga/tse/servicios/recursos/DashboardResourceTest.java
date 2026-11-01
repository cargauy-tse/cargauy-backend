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
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltroDashboardParams;
import uy.carga.tse.logica.dashboard.DashboardServicioLocal;
import uy.carga.tse.logica.dashboard.DashboardServicioLocal.ArchivoCsv;
import uy.carga.tse.servicios.JaxRsFalso;

class DashboardResourceTest {

    private final DashboardResource recurso = new DashboardResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.dashboardServicio = mock(DashboardServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void obtenerDelega() {
        FiltroDashboardParams filtro = new FiltroDashboardParams();
        DashboardDto dashboard = mock(DashboardDto.class);
        when(recurso.dashboardServicio.obtener(filtro)).thenReturn(dashboard);

        assertSame(dashboard, recurso.obtener(filtro));
    }

    @Test
    void elCsvSeDescargaComoAdjuntoEnUtf8() {
        FiltroDashboardParams filtro = new FiltroDashboardParams();
        when(recurso.dashboardServicio.exportarCsv(filtro)).thenReturn(
            new ArchivoCsv("dashboard_2026-01-01_2026-01-31.csv", "a,b\n")
        );

        Response r = recurso.exportarCsv(filtro);

        assertEquals(200, r.getStatus());
        assertEquals("a,b\n", r.getEntity());
        assertEquals(
            "text/csv; charset=UTF-8",
            r.getHeaderString("Content-Type")
        );
        assertEquals(
            "attachment; filename=\"dashboard_2026-01-01_2026-01-31.csv\"",
            r.getHeaderString("Content-Disposition")
        );
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
    }
}
