package uy.carga.tse.logica.nodo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

class MonitorNodosPerifericosTest {

    private static final Instant AHORA = Instant.parse("2026-11-01T12:00:00Z");

    private final MonitorNodosPerifericos monitor =
        new MonitorNodosPerifericos();

    @BeforeEach
    void preparar() {
        monitor.nodoRepositorio = mock(NodoPerifericoRepositorio.class);
        monitor.nodoServicio = mock(NodoPerifericoServicioLocal.class);
        monitor.configuracionRepositorio = mock(ConfiguracionRepositorio.class);
        monitor.ejecucionRepositorio = mock(EjecucionTareaRepositorio.class);
        monitor.reloj = new MutableClock(AHORA);
        when(
            monitor.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenReturn(1);
        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setIntervaloChequeoNodos(Duration.ofSeconds(30));
        when(monitor.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
    }

    @Test
    void consultaSoloLosNodosDeTrackingVencidosSegunElIntervalo() {
        UUID id = UUID.randomUUID();
        when(
            monitor.nodoRepositorio.vencidos(
                TipoNodoPeriferico.TRACKING,
                AHORA.minusSeconds(30)
            )
        ).thenReturn(List.of(id));

        assertEquals(1, monitor.chequear());

        verify(monitor.nodoServicio).verificar(id);
        verify(monitor.ejecucionRepositorio).finalizar(
            eq(MonitorNodosPerifericos.TAREA),
            any(),
            any()
        );
    }

    @Test
    void unNodoCaidoNoCortaLaCorrida() {
        UUID caido = UUID.randomUUID();
        UUID otro = UUID.randomUUID();
        UUID roto = UUID.randomUUID();
        when(monitor.nodoRepositorio.vencidos(any(), any())).thenReturn(
            List.of(caido, roto, otro)
        );
        when(monitor.nodoServicio.verificar(caido)).thenThrow(
            new ServicioNoDisponibleException(
                CodigoError.NODO_PERIFERICO_SIN_RESPUESTA,
                "sin respuesta"
            )
        );
        when(monitor.nodoServicio.verificar(roto)).thenThrow(
            new IllegalStateException("inesperado")
        );

        assertEquals(3, monitor.chequear());

        verify(monitor.nodoServicio).verificar(otro);
        verify(monitor.ejecucionRepositorio).finalizar(
            eq(MonitorNodosPerifericos.TAREA),
            any(),
            any()
        );
    }

    @Test
    void siOtraInstanciaTieneLaTareaNoHaceNada() {
        when(
            monitor.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenReturn(0);
        when(
            monitor.ejecucionRepositorio.porNombre(
                MonitorNodosPerifericos.TAREA
            )
        ).thenReturn(Optional.of(new EjecucionTarea()));

        assertEquals(-1, monitor.chequear());

        verifyNoInteractions(monitor.nodoServicio, monitor.nodoRepositorio);
    }

    @Test
    void siFallaLaConsultaLiberaElArriendo() {
        when(monitor.nodoRepositorio.vencidos(any(), any())).thenThrow(
            new IllegalStateException("base caida")
        );

        monitor.alVencer();

        verify(monitor.ejecucionRepositorio).liberar(
            eq(MonitorNodosPerifericos.TAREA),
            any()
        );
    }
}
