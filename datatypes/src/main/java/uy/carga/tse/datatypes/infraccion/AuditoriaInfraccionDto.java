package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.UUID;

public record AuditoriaInfraccionDto(
    Instant timestamp,
    String accion,
    // null si la accion no cambio el estado
    String estadoAnterior,
    String estadoNuevo,
    String fundamento,
    // null en las acciones automaticas del sistema
    UUID usuarioId,
    String usuarioNombre
) {}
