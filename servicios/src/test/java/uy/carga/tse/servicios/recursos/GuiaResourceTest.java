package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.json.bind.Jsonb;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.servicios.ConfiguracionJson;

/** Solo la lectura de la parte "evento" del multipart. */
class GuiaResourceTest {

    private final Jsonb jsonb = new ConfiguracionJson().getContext(
        Object.class
    );

    @Test
    void leeElEventoDeLaParteMultipart() {
        CrearEventoViajeDto evento = GuiaResource.leerEvento(
            "{\"tipo\":\"INCIDENTE\"," +
                "\"id\":\"00000000-0000-0000-0000-000000000001\"," +
                "\"timestamp\":\"2026-10-16T15:00:00Z\"," +
                "\"descripcion\":\"Pinchadura\"}",
            jsonb
        ).orElseThrow();

        CrearEventoIncidenteDto incidente = assertInstanceOf(
            CrearEventoIncidenteDto.class,
            evento
        );
        assertEquals("Pinchadura", incidente.descripcion());
    }

    @Test
    void sinEventoOConJsonInvalidoNoDevuelveNada() {
        assertTrue(GuiaResource.leerEvento(null, jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("  ", jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("{no es json", jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("null", jsonb).isEmpty());
        assertTrue(
            GuiaResource.leerEvento("{\"tipo\":\"OTRO\"}", jsonb).isEmpty()
        );
    }
}
