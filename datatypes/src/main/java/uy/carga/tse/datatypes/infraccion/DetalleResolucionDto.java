package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;

public record DetalleResolucionDto(
    // CONFIRMAR o DESESTIMAR
    String decision,
    String fundamento,
    Instant resuelto,
    // El funcionario que resolvio; null en las resoluciones anteriores a V26
    AutorDto autor
) {}
