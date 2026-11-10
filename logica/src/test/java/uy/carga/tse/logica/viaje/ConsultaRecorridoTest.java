package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.evento.EventoViajeRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;
import uy.carga.tse.logica.tracking.PosicionAuditada;
import uy.carga.tse.logica.tracking.PosicionTracking;

class ConsultaRecorridoTest {

    private static final Instant INICIO = Instant.parse("2026-10-20T11:00:00Z");
    private static final Instant FIN = Instant.parse("2026-10-20T15:00:00Z");
    private static final Instant AHORA = Instant.parse("2026-10-20T13:00:00Z");

    private static final PosicionTracking PRIMERA = new PosicionTracking(
        Instant.parse("2026-10-20T11:30:00Z"),
        -56.1645,
        -34.9011
    );
    private static final PosicionTracking SEGUNDA = new PosicionTracking(
        Instant.parse("2026-10-20T12:00:00Z"),
        -56.1700,
        -34.8900
    );

    private final ConsultaRecorrido consulta = new ConsultaRecorrido();
    private final Guia guia = conId(new Guia());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final EventoInicio inicio = conId(new EventoInicio());
    private final EventoFin fin = conId(new EventoFin());
    private final ConfiguracionSistema configuracion =
        new ConfiguracionSistema();

    @BeforeEach
    void preparar() {
        consulta.guiaRepositorio = mock(GuiaRepositorio.class);
        consulta.eventoRepositorio = mock(EventoViajeRepositorio.class);
        consulta.trackingRepositorio = mock(EventosTrackingRepositorio.class);
        consulta.recorridos = mock(RecorridosGuia.class);
        consulta.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        consulta.reloj = new MutableClock(AHORA);

        vehiculo.setMatricula("SAB1234");
        guia.setVehiculo(vehiculo);
        guia.setEstado(EstadoGuia.FINALIZADA);
        inicio.setTimestamp(INICIO);
        fin.setTimestamp(FIN);
        configuracion.setToleranciaDesvioRuta(new BigDecimal("500"));

        when(consulta.guiaRepositorio.conVehiculo(guia.getId())).thenReturn(
            Optional.of(guia)
        );
        when(consulta.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(inicio, fin)
        );
        when(consulta.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
    }

    @Test
    void unViajeFinalizadoUsaElRecorridoGuardado() {
        when(consulta.recorridos.almacenadas(guia.getId())).thenReturn(
            medidas(PRIMERA, SEGUNDA)
        );

        RecorridoGuiaDto recorrido = consulta.de(guia.getId()).orElseThrow();

        assertEquals(PRIMERA.timestamp(), recorrido.desde());
        assertEquals(SEGUNDA.timestamp(), recorrido.hasta());
        assertFalse(recorrido.enCurso());
        verifyNoInteractions(consulta.trackingRepositorio);
    }

    @Test
    void unViajeFinalizadoSinAuditarLeeElTrackingEntreElInicioYElFin() {
        when(consulta.recorridos.almacenadas(guia.getId())).thenReturn(
            List.of()
        );
        when(
            consulta.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of(PRIMERA, SEGUNDA));
        when(
            consulta.recorridos.medir(guia.getId(), List.of(PRIMERA, SEGUNDA))
        ).thenReturn(medidas(PRIMERA, SEGUNDA));

        RecorridoGuiaDto recorrido = consulta.de(guia.getId()).orElseThrow();

        assertEquals(SEGUNDA.timestamp(), recorrido.hasta());
        assertFalse(recorrido.enCurso());
    }

    @Test
    void unViajeEnCursoLeeElTrackingDesdeElInicioHastaAhora() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        when(consulta.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(inicio)
        );
        when(
            consulta.trackingRepositorio.posiciones("SAB1234", INICIO, AHORA)
        ).thenReturn(List.of(PRIMERA));
        when(
            consulta.recorridos.medir(guia.getId(), List.of(PRIMERA))
        ).thenReturn(medidas(PRIMERA));

        RecorridoGuiaDto recorrido = consulta.de(guia.getId()).orElseThrow();

        assertTrue(recorrido.enCurso());
        verify(consulta.recorridos, never()).almacenadas(any());
    }

    @Test
    void unViajeQueNoEmpezoNoTieneRecorrido() {
        guia.setEstado(EstadoGuia.PENDIENTE);

        assertTrue(consulta.de(guia.getId()).isEmpty());
        verifyNoInteractions(consulta.recorridos, consulta.trackingRepositorio);
    }

    @Test
    void sinPosicionesNoHayRecorrido() {
        when(consulta.recorridos.almacenadas(guia.getId())).thenReturn(
            List.of()
        );
        when(
            consulta.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of());
        when(consulta.recorridos.medir(guia.getId(), List.of())).thenReturn(
            List.of()
        );

        assertTrue(consulta.de(guia.getId()).isEmpty());
    }

    private static List<PosicionAuditada> medidas(
        PosicionTracking... posiciones
    ) {
        return List.of(posiciones)
            .stream()
            .map(p -> new PosicionAuditada(p, 0.0))
            .toList();
    }
}
