package uy.carga.tse.logica.infraccion;

import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;

/**
 * Registro de la pista de auditoria con lo que se muestra de su caso, armado
 * directamente por la consulta. Los datos de la infraccion o de la
 * recurrente quedan en null segun de cual sea el registro; la empresa ya
 * viene resuelta de la que corresponda.
 */
public record FilaAuditoriaInfraccion(
    UUID id,
    Instant timestamp,
    AccionInfraccion accion,
    EstadoInfraccion estadoAnterior,
    EstadoInfraccion estadoNuevo,
    UUID infraccionId,
    TipoInfraccion tipoInfraccion,
    EstadoInfraccion estadoInfraccion,
    UUID infraccionRecurrenteId,
    TipoInfraccionRecurrente tipoRecurrente,
    UUID empresaId,
    String empresaNombre,
    String matricula,
    UUID usuarioId,
    String usuarioNombre,
    String usuarioApellido
) {}
