package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ResumenInfraccionRecurrenteDto(
    UUID id,
    String tipo,
    UUID empresaId,
    String empresaNombre,
    Instant fecha,
    List<UUID> infracciones
) {}
