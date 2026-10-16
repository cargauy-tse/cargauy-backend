package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.UUID;

public record ResumenInfraccionDto(
    UUID id,
    String tipo,
    String estado,
    UUID empresaId,
    String empresaNombre,
    // null si la infraccion no esta asociada a un vehiculo
    UUID vehiculoId,
    String matricula,
    Instant creado,
    // null mientras no se notifico a la empresa
    Instant limiteDescargo
) {}
