package uy.carga.tse.logica.infraccion;

import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Fila de los listados de infracciones, armada directamente por la consulta
 * (sin cargar las entidades ni sus asociaciones lazy).
 */
public record FilaInfraccion(
    UUID id,
    TipoInfraccion tipo,
    EstadoInfraccion estado,
    UUID empresaId,
    String empresaNombre,
    UUID vehiculoId,
    String matricula,
    Instant creado,
    Instant limiteDescargo
) {}
