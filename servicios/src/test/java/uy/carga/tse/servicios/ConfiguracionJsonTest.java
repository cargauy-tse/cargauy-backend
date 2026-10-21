package uy.carga.tse.servicios;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.json.bind.Jsonb;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;

class ConfiguracionJsonTest {

    private static final UUID ID = UUID.fromString(
        "00000000-0000-0000-0000-000000000001"
    );
    private static final UUID EMPRESA_ID = UUID.fromString(
        "00000000-0000-0000-0000-000000000002"
    );

    private final Jsonb jsonb = new ConfiguracionJson().getContext(
        Object.class
    );

    @Test
    void serializaLosCamposEnElOrdenDelDtoYLosNullComoNull() {
        assertEquals(
            "{\"id\":\"00000000-0000-0000-0000-000000000001\"," +
                "\"empresaId\":\"00000000-0000-0000-0000-000000000002\"," +
                "\"rubroCliente\":\"ALIMENTOS\",\"tipoCarga\":\"GENERAL\"," +
                "\"pesoCarga\":15000.5,\"fecha\":\"2026-10-16\"," +
                "\"origen\":\"Montevideo\",\"destino\":\"Salto\"," +
                "\"ubicacionOrigen\":{\"latitud\":-34.9,\"longitud\":-56.2}," +
                "\"ubicacionDestino\":{\"latitud\":-31.4,\"longitud\":-58.0}," +
                "\"estado\":\"INCOMPLETA\",\"vehiculoId\":null," +
                "\"choferId\":null,\"creado\":\"2026-10-15T12:00:00Z\"," +
                "\"vehiculoMatricula\":null,\"choferNombre\":null," +
                "\"choferApellido\":null}",
            jsonb.toJson(detalle())
        );
    }

    @Test
    void ordenaTambienLosRecordsDentroDeUnaPagina() {
        PaginaDto<CoordenadaDto> pagina = new PaginaDto<>(
            List.of(new CoordenadaDto(-34.9, -56.2)),
            1,
            20,
            1,
            1
        );

        assertEquals(
            "{\"contenido\":[{\"latitud\":-34.9,\"longitud\":-56.2}]," +
                "\"page\":1,\"size\":20,\"totalElementos\":1," +
                "\"totalPaginas\":1}",
            jsonb.toJson(pagina)
        );
    }

    @Test
    void laDeserializacionNoCambia() {
        CrearGuiaDto dto = jsonb.fromJson(
            "{\"destino\":\"Salto\",\"empresaId\":\"" +
                EMPRESA_ID +
                "\",\"fecha\":\"2026-10-16\"," +
                "\"ubicacionOrigen\":{\"longitud\":-56.2,\"latitud\":-34.9}}",
            CrearGuiaDto.class
        );

        assertEquals("Salto", dto.destino());
        assertEquals(EMPRESA_ID, dto.empresaId());
        assertEquals(LocalDate.of(2026, 10, 16), dto.fecha());
        assertEquals(new CoordenadaDto(-34.9, -56.2), dto.ubicacionOrigen());
    }

    private static DetalleGuiaDto detalle() {
        return new DetalleGuiaDto(
            ID,
            EMPRESA_ID,
            "ALIMENTOS",
            "GENERAL",
            new BigDecimal("15000.5"),
            LocalDate.of(2026, 10, 16),
            "Montevideo",
            "Salto",
            new CoordenadaDto(-34.9, -56.2),
            new CoordenadaDto(-31.4, -58.0),
            "INCOMPLETA",
            null,
            null,
            Instant.parse("2026-10-15T12:00:00Z"),
            null,
            null,
            null
        );
    }
}
