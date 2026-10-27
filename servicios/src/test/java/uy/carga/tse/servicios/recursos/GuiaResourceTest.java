package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.json.bind.Jsonb;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.servicios.ConfiguracionJson;

/** La lectura de la parte "evento" del multipart y del cuerpo del alta. */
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

    @Test
    void leeLaRutaEsperadaDelAlta() {
        CrearGuiaDto dto = jsonb.fromJson(
            "{\"empresaId\":\"00000000-0000-0000-0000-000000000001\"," +
                "\"rubroCliente\":\"ALIMENTOS\",\"tipoCarga\":\"GENERAL\"," +
                "\"pesoCarga\":15000,\"fecha\":\"2026-10-20\"," +
                "\"origen\":\"Montevideo\",\"destino\":\"Salto\"," +
                "\"ubicacionOrigen\":{\"latitud\":-34.9,\"longitud\":-56.19}," +
                "\"ubicacionDestino\":{\"latitud\":-31.38,\"longitud\":-57.97}," +
                "\"rutaEsperada\":{\"polilinea\":\"_p~iF~ps|U_ulLnnqC\"," +
                "\"distanciaKm\":512.347,\"duracionSegundos\":22140}}",
            CrearGuiaDto.class
        );

        assertEquals(
            new RutaGuiaDto(
                "_p~iF~ps|U_ulLnnqC",
                new BigDecimal("512.347"),
                22140
            ),
            dto.rutaEsperada()
        );
    }
}
