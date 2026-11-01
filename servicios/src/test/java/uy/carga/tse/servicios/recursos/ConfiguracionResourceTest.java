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
import uy.carga.tse.datatypes.configuracion.DetalleConfiguracionFiscalizacionDto;
import uy.carga.tse.datatypes.configuracion.ModificarConfiguracionFiscalizacionDto;
import uy.carga.tse.logica.configuracion.ConfiguracionServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class ConfiguracionResourceTest {

    private final ConfiguracionResource recurso = new ConfiguracionResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.configuracionServicio = mock(ConfiguracionServicioLocal.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void obtenerYModificarDelegan() {
        DetalleConfiguracionFiscalizacionDto detalle = mock(
            DetalleConfiguracionFiscalizacionDto.class
        );
        ModificarConfiguracionFiscalizacionDto dto = mock(
            ModificarConfiguracionFiscalizacionDto.class
        );
        when(recurso.configuracionServicio.obtenerFiscalizacion()).thenReturn(
            detalle
        );
        when(
            recurso.configuracionServicio.modificarFiscalizacion(dto)
        ).thenReturn(detalle);

        assertSame(detalle, recurso.obtener());
        assertSame(detalle, recurso.modificar(dto));
    }
}
