package uy.carga.tse.entidades;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.enums.EtapaEvento;

class EventoViajeTest {

    @Test
    void cadaTipoDeEventoTieneSuEtapa() {
        assertEquals(EtapaEvento.APERTURA, new EventoInicio().etapa());
        assertEquals(EtapaEvento.DURANTE, new EventoCarga().etapa());
        assertEquals(EtapaEvento.DURANTE, new EventoDescarga().etapa());
        assertEquals(EtapaEvento.DURANTE, new EventoIncidente().etapa());
        assertEquals(EtapaEvento.CIERRE, new EventoFin().etapa());
    }

    @Test
    void elIdLoPuedeAsignarElCliente() {
        UUID id = UUID.randomUUID();
        EventoViaje evento = new EventoCarga();

        evento.setId(id);

        assertEquals(id, evento.getId());
    }
}
