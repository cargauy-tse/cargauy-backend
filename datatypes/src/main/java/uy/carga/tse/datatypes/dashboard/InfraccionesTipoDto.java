package uy.carga.tse.datatypes.dashboard;

/**
 * Infracciones detectadas de un tipo y en que estado estan.
 * {@code tasaConfirmacion} = confirmadas / detectadas (entre 0 y 1); null si
 * no hay detectadas.
 */
public record InfraccionesTipoDto(
    String tipo,
    long detectadas,
    long confirmadas,
    long desestimadas,
    // Notificadas o en descargo: todavia sin resolver
    long enProceso,
    Double tasaConfirmacion
) {}
