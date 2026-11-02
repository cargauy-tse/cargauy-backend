package uy.carga.tse.ingestatracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EventoTrackingTest {

    private static String json(String timestamp, String coordenadas) {
        return """
        {"matricula":"SBA1234","timestamp":"%s",\
        "geom":{"type":"Point","coordinates":%s}}""".formatted(
            timestamp,
            coordenadas
        );
    }

    @Test
    void parseaUnEventoValido() {
        EventoTracking evento = EventoTracking.desdeJson(
            json("2026-10-14T15:30:00Z", "[-56.1645, -34.9011]")
        );

        assertEquals("SBA1234", evento.matricula());
        assertEquals(Instant.parse("2026-10-14T15:30:00Z"), evento.timestamp());
        assertEquals(-56.1645, evento.longitud());
        assertEquals(-34.9011, evento.latitud());
        assertEquals("SBA1234_2026-10-14T15:30:00Z", evento.id());
    }

    @Test
    void elMismoInstanteDaElMismoIdAunqueEsteEscritoDistinto() {
        String id = EventoTracking.desdeJson(
            json("2026-10-14T15:30:00Z", "[-56, -34]")
        ).id();

        assertEquals(
            id,
            EventoTracking.desdeJson(
                json("2026-10-14T15:30:00.000Z", "[-56, -34]")
            ).id()
        );
        assertEquals(
            id,
            EventoTracking.desdeJson(
                json("2026-10-14T12:30:00-03:00", "[-56, -34]")
            ).id()
        );
        assertEquals(
            id,
            EventoTracking.desdeJson(
                json("2026-10-14T15:30:00.0004Z", "[-56, -34]")
            ).id()
        );
    }

    @Test
    void sinProveedorQuedaEnNull() {
        EventoTracking evento = EventoTracking.desdeJson(
            json("2026-10-14T15:30:00Z", "[-56, -34]")
        );

        assertNull(evento.proveedor());
    }

    @Test
    void leeElProveedorSinEspaciosAlrededor() {
        EventoTracking evento = EventoTracking.desdeJson(
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56,-34]},\
            "proveedor":" tracking-sur "}"""
        );

        assertEquals("tracking-sur", evento.proveedor());
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "no es json",
            "[]",
            "{}",
            """
            {"matricula":"","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56,-34]}}""",
            """
            {"matricula":123,"timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56,-34]}}""",
            """
            {"matricula":"SBA1234","timestamp":"ayer",\
            "geom":{"type":"Point","coordinates":[-56,-34]}}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z"}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"LineString","coordinates":[-56,-34]}}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56]}}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":["-56","-34"]}}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-34,-156]}}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56,-34]},"proveedor":"  "}""",
            """
            {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
            "geom":{"type":"Point","coordinates":[-56,-34]},"proveedor":7}""",
        }
    )
    void rechazaLosMensajesQueNoRespetanElFormato(String json) {
        assertThrows(EventoInvalidoException.class, () ->
            EventoTracking.desdeJson(json)
        );
    }

    @Test
    void rechazaUnMensajeSinValue() {
        assertThrows(EventoInvalidoException.class, () ->
            EventoTracking.desdeJson(null)
        );
    }
}
