package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;

public record DetalleResolucionDto(
    // CONFIRMAR o DESESTIMAR
    String decision,
    String fundamento,
    Instant resuelto
) {}
