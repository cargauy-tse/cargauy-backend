package uy.carga.tse.logica.notificacion;

import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/** Fila del listado de notificaciones, armada directamente por la consulta. */
public record FilaNotificacion(
    UUID id,
    UUID infraccionId,
    TipoInfraccion tipoInfraccion,
    UUID empresaId,
    String empresaNombre,
    Instant timestamp,
    boolean leida
) {}
