package uy.carga.tse.datatypes.dashboard;

/**
 * Totales de infracciones detectadas en el periodo. Si se filtra por tipo de
 * carga o por zonas, solo cuentan las infracciones asociadas a una guia
 * ({@code soloConGuia}): las demas (ej. un pesaje sin viaje) no tienen tipo de
 * carga ni recorrido con que compararlas.
 */
public record ResumenInfraccionesDto(
    long detectadas,
    long confirmadas,
    long desestimadas,
    long enProceso,
    Double tasaConfirmacion,
    boolean soloConGuia
) {}
