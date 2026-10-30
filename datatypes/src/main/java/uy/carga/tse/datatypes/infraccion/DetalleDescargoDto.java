package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;

public record DetalleDescargoDto(
    String descripcion,
    Instant presentado,
    // El encargado que lo presento; null en los descargos anteriores a V26
    AutorDto autor
) {}
