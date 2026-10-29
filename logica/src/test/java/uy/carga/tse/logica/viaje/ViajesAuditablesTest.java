package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.evento.EventoViajeRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

class ViajesAuditablesTest {

    private final ViajesAuditables viajes = new ViajesAuditables();
    private final Guia guia = conId(new Guia());
    private final EventoInicio inicio = conId(new EventoInicio());
    private final EventoFin fin = conId(new EventoFin());

    @BeforeEach
    void preparar() {
        viajes.guiaRepositorio = mock(GuiaRepositorio.class);
        viajes.eventoRepositorio = mock(EventoViajeRepositorio.class);
        guia.setEstado(EstadoGuia.FINALIZADA);
        guia.setVehiculo(conId(new Vehiculo()));
        inicio.setTimestamp(Instant.parse("2026-10-20T10:00:00Z"));
        fin.setTimestamp(Instant.parse("2026-10-20T18:00:00Z"));
        when(viajes.guiaRepositorio.conVehiculo(guia.getId())).thenReturn(
            Optional.of(guia)
        );
        when(viajes.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(inicio, fin)
        );
    }

    @Test
    void cargaElViajeDelFinDelMensaje() {
        ViajeAuditable viaje = viajes
            .cargar(new ViajeFinalizado(guia.getId(), fin.getId()))
            .orElseThrow();

        assertEquals(guia, viaje.guia());
        assertEquals(guia.getVehiculo(), viaje.vehiculo());
        assertEquals(inicio, viaje.inicio());
        assertEquals(fin, viaje.fin());
    }

    @Test
    void ignoraElMensajeDeUnFinQueFueReemplazado() {
        assertTrue(
            viajes
                .cargar(new ViajeFinalizado(guia.getId(), UUID.randomUUID()))
                .isEmpty()
        );
    }

    @Test
    void descartaElMensajeSiLaGuiaNoEstaFinalizada() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        assertThrows(MensajeInvalidoException.class, () ->
            viajes.cargar(new ViajeFinalizado(guia.getId(), fin.getId()))
        );
    }

    @Test
    void descartaElMensajeSiLaGuiaNoTieneInicio() {
        when(viajes.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(fin)
        );

        assertThrows(MensajeInvalidoException.class, () ->
            viajes.cargar(new ViajeFinalizado(guia.getId(), fin.getId()))
        );
    }

    @Test
    void descartaElMensajeDeUnaGuiaQueNoExiste() {
        UUID otra = UUID.randomUUID();
        when(viajes.guiaRepositorio.conVehiculo(otra)).thenReturn(
            Optional.empty()
        );

        assertThrows(MensajeInvalidoException.class, () ->
            viajes.cargar(new ViajeFinalizado(otra, fin.getId()))
        );
    }
}
