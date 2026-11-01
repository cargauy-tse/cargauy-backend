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
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class PerfilResourceTest {

    private final PerfilResource recurso = new PerfilResource();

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
    void devuelveElPerfilDeLaSesion() {
        DetalleUsuarioDto perfil = mock(DetalleUsuarioDto.class);
        when(recurso.usuarioServicio.obtenerPerfil()).thenReturn(perfil);

        assertSame(perfil, recurso.obtener());
    }
}
