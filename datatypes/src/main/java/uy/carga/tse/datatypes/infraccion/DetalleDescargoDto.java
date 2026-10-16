package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;

public record DetalleDescargoDto(String descripcion, Instant presentado) {}
