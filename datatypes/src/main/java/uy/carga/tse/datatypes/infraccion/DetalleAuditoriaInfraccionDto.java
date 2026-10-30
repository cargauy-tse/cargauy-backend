package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.UUID;

/** Un registro de la pista de auditoria con el caso al que pertenece. */
public record DetalleAuditoriaInfraccionDto(
    UUID id,
    Instant timestamp,
    String accion,
    // null si la accion no cambio el estado
    String estadoAnterior,
    String estadoNuevo,
    // Exactamente uno de los dos: el registro es de una infraccion o de una
    // infraccion recurrente
    UUID infraccionId,
    UUID infraccionRecurrenteId,
    // Tipo de la infraccion o de la recurrente
    String tipo,
    // Estado actual de la infraccion; null en las recurrentes
    String estadoInfraccion,
    UUID empresaId,
    String empresaNombre,
    // null si no hay un vehiculo asociado
    String matricula,
    // null en las acciones automaticas del sistema
    UUID usuarioId,
    String usuarioNombre
) {}
