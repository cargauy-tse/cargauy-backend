package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.UUID;

/** Fila del listado de la pista de auditoria de los administradores. */
public record ResumenAuditoriaInfraccionDto(
    UUID id,
    Instant timestamp,
    String accion,
    // Exactamente uno de los dos: el registro es de una infraccion o de una
    // infraccion recurrente
    UUID infraccionId,
    UUID infraccionRecurrenteId,
    // Tipo de la infraccion o de la recurrente
    String tipo,
    UUID empresaId,
    String empresaNombre,
    // null en las acciones automaticas del sistema
    UUID usuarioId,
    String usuarioNombre
) {}
