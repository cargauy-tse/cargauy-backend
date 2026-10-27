package uy.carga.tse.servicios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.evento.CrearEventoCargaDto;
import uy.carga.tse.datatypes.evento.CrearEventoDescargaDto;
import uy.carga.tse.datatypes.evento.CrearEventoFinDto;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoInicioDto;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.guia.CoordenadaDto;

class EventoViajeJsonTest {

    private static final UUID ID = UUID.fromString(
        "00000000-0000-0000-0000-000000000001"
    );
    private static final String TIMESTAMP = "2026-10-16T15:00:00Z";

    private final Jsonb jsonb = new ConfiguracionJson().getContext(
        Object.class
    );

    @Test
    void deserializaCadaTipoASuDto() {
        assertInstanceOf(CrearEventoInicioDto.class, leer("INICIO", ""));
        assertInstanceOf(CrearEventoFinDto.class, leer("FIN", ""));
        assertInstanceOf(
            CrearEventoDescargaDto.class,
            leer("DESCARGA", ",\"peso\":10")
        );
        assertInstanceOf(
            CrearEventoIncidenteDto.class,
            leer("INCIDENTE", ",\"descripcion\":\"Pinchadura\"")
        );
    }

    @Test
    void leeLosCamposComunesYLosPropios() {
        CrearEventoCargaDto carga = (CrearEventoCargaDto) leer(
            "CARGA",
            ",\"peso\":1200.5"
        );

        assertEquals(ID, carga.id());
        assertEquals(Instant.parse(TIMESTAMP), carga.timestamp());
        assertEquals(new BigDecimal("1200.5"), carga.peso());
    }

    @Test
    void leeLaUbicacionSiViene() {
        CrearEventoViajeDto incidente = leer(
            "INCIDENTE",
            ",\"descripcion\":\"Pinchadura\"," +
                "\"ubicacion\":{\"latitud\":-34.9,\"longitud\":-56.19}"
        );

        assertEquals(new CoordenadaDto(-34.9, -56.19), incidente.ubicacion());
    }

    @Test
    void laUbicacionEsOpcional() {
        assertNull(leer("INICIO", "").ubicacion());
    }

    @Test
    void rechazaUnTipoDesconocido() {
        assertThrows(JsonbException.class, () -> leer("PARADA", ""));
    }

    private CrearEventoViajeDto leer(String tipo, String campos) {
        return jsonb.fromJson(
            "{\"tipo\":\"" +
                tipo +
                "\",\"id\":\"" +
                ID +
                "\",\"timestamp\":\"" +
                TIMESTAMP +
                "\"" +
                campos +
                "}",
            CrearEventoViajeDto.class
        );
    }
}
