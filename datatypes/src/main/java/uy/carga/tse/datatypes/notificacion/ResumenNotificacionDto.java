package uy.carga.tse.datatypes.notificacion;

import java.time.Instant;
import java.util.UUID;

/** Aviso a un encargado de que se detecto una infraccion de su empresa. */
public record ResumenNotificacionDto(
    UUID id,
    UUID infraccionId,
    String tipoInfraccion,
    UUID empresaId,
    String empresaNombre,
    Instant timestamp,
    boolean leida
) {}
