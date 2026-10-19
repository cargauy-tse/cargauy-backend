package uy.carga.tse.logica.evento;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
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
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

class FinalizacionViajesTest {

    private static final Instant AHORA = Instant.parse("2026-10-16T15:00:00Z");
    private static final Duration PERIODO_MAXIMO = Duration.ofHours(12);

    private final FinalizacionViajes finalizacion = new FinalizacionViajes();

    @BeforeEach
    void preparar() {
        finalizacion.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        finalizacion.eventoRepositorio = mock(EventoViajeRepositorio.class);
        finalizacion.servicioEventos = mock(EventoViajeServicioLocal.class);
        finalizacion.reloj = new MutableClock(AHORA);

        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setPeriodoMaximoViaje(PERIODO_MAXIMO);
        when(finalizacion.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
    }

    @Test
    void finalizaLosViajesEnCursoQueSuperanElPeriodoMaximo() {
        UUID vencida = UUID.randomUUID();
        when(
            finalizacion.eventoRepositorio.guiasIniciadasAntesDe(
                EstadoGuia.EN_CURSO,
                AHORA.minus(PERIODO_MAXIMO)
            )
        ).thenReturn(List.of(vencida));

        finalizacion.finalizar();

        verify(finalizacion.servicioEventos).finalizarPorVencimiento(vencida);
    }

    @Test
    void unErrorNoFrenaLaFinalizacionDeLasDemas() {
        UUID falla = UUID.randomUUID();
        UUID siguiente = UUID.randomUUID();
        when(
            finalizacion.eventoRepositorio.guiasIniciadasAntesDe(any(), any())
        ).thenReturn(List.of(falla, siguiente));
        doThrow(new IllegalStateException("falla"))
            .when(finalizacion.servicioEventos)
            .finalizarPorVencimiento(falla);

        finalizacion.finalizar();

        verify(finalizacion.servicioEventos).finalizarPorVencimiento(siguiente);
    }

    @Test
    void sinConfiguracionNoFinalizaNada() {
        when(finalizacion.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );

        finalizacion.finalizar();

        verifyNoInteractions(finalizacion.eventoRepositorio);
        verifyNoInteractions(finalizacion.servicioEventos);
    }
}
