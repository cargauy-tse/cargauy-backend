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
import uy.carga.tse.datatypes.notificacion.CantidadNotificacionesDto;
import uy.carga.tse.datatypes.notificacion.ResumenNotificacionDto;
import uy.carga.tse.logica.notificacion.NotificacionServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class NotificacionResourceTest {

    private final NotificacionResource recurso = new NotificacionResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.notificacionServicio = mock(NotificacionServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void listarPasaElFiltroDeNoLeidas() {
        ResumenNotificacionDto n = mock(ResumenNotificacionDto.class);
        when(recurso.notificacionServicio.listar(eq(true), any())).thenReturn(
            Recursos.pagina(List.of(n))
        );

        assertEquals(
            List.of(n),
            recurso.listar(true, Recursos.params()).contenido()
        );
    }

    @Test
    void listarTieneOrdenFijo() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(false, Recursos.params("creado"))
        );
        verifyNoInteractions(recurso.notificacionServicio);
    }

    @Test
    void contarYMarcarDelegan() {
        CantidadNotificacionesDto cantidad = mock(
            CantidadNotificacionesDto.class
        );
        when(recurso.notificacionServicio.contarNoLeidas()).thenReturn(
            cantidad
        );
        UUID id = UUID.randomUUID();

        assertSame(cantidad, recurso.contarNoLeidas());
        recurso.marcarLeida(id);
        recurso.marcarTodasLeidas();

        verify(recurso.notificacionServicio).marcarLeida(id);
        verify(recurso.notificacionServicio).marcarTodasLeidas();
    }
}
