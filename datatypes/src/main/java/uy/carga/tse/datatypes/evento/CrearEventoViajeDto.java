package uy.carga.tse.datatypes.evento;

import jakarta.json.bind.annotation.JsonbSubtype;
import jakarta.json.bind.annotation.JsonbTypeInfo;
import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CoordenadaDto;

/**
 * Evento de viaje que registra el chofer. El JSON trae el tipo en
 * {@code "tipo"} (INICIO, CARGA, DESCARGA, INCIDENTE o FIN).
 * <p>
 * El id lo genera la app (UUID aleatorio) al registrar el evento, aunque no
 * tenga conexion, y pasa a ser el id del evento: reenviarlo no lo duplica.
 * Un tipo nuevo se agrega aca y en el switch de EventoViajeMapper.
 */
@JsonbTypeInfo(
    key = "tipo",
    value = {
        @JsonbSubtype(alias = "INICIO", type = CrearEventoInicioDto.class),
        @JsonbSubtype(alias = "CARGA", type = CrearEventoCargaDto.class),
        @JsonbSubtype(alias = "DESCARGA", type = CrearEventoDescargaDto.class),
        @JsonbSubtype(
            alias = "INCIDENTE",
            type = CrearEventoIncidenteDto.class
        ),
        @JsonbSubtype(alias = "FIN", type = CrearEventoFinDto.class),
    }
)
public sealed interface CrearEventoViajeDto
    permits
        CrearEventoInicioDto,
        CrearEventoCargaDto,
        CrearEventoDescargaDto,
        CrearEventoIncidenteDto,
        CrearEventoFinDto
{
    UUID id();

    /** Cuando ocurrio, segun el reloj del dispositivo. */
    Instant timestamp();

    /**
     * Donde ocurrio, segun el dispositivo. Opcional: sin permiso, sin GPS o
     * sin senal el evento se registra igual.
     */
    CoordenadaDto ubicacion();
}
