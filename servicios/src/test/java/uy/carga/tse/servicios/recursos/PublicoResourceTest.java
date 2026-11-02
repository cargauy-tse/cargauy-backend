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
import uy.carga.tse.datatypes.permiso.ValidacionPermisoDto;
import uy.carga.tse.datatypes.permiso.ValidarPermisoParams;
import uy.carga.tse.datatypes.publico.EstadisticasPublicasDto;
import uy.carga.tse.logica.empresa.EmpresaServicioLocal;
import uy.carga.tse.logica.estadistica.EstadisticaPublicaServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class PublicoResourceTest {

    private final PublicoResource recurso = new PublicoResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.empresaServicio = mock(EmpresaServicioLocal.class);
        recurso.estadisticaServicio = mock(
            EstadisticaPublicaServicioLocal.class
        );
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void lasEstadisticasSeCacheanCincoMinutos() {
        EstadisticasPublicasDto estadisticas = mock(
            EstadisticasPublicasDto.class
        );
        when(recurso.estadisticaServicio.obtener()).thenReturn(estadisticas);

        Response r = recurso.estadisticas();

        assertEquals(200, r.getStatus());
        assertSame(estadisticas, r.getEntity());
        assertEquals("public, max-age=300", r.getHeaderString("Cache-Control"));
    }

    @Test
    void laValidacionDelPermisoNoSeCachea() {
        ValidacionPermisoDto resultado = mock(ValidacionPermisoDto.class);
        when(recurso.empresaServicio.validarPermiso("42", "ABC")).thenReturn(
            resultado
        );

        Response r = recurso.validarPermiso(
            new ValidarPermisoParams("42", "ABC")
        );

        assertEquals(200, r.getStatus());
        assertSame(resultado, r.getEntity());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
    }
}
