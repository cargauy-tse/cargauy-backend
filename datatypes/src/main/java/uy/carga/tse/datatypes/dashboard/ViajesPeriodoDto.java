package uy.carga.tse.datatypes.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Viajes finalizados en un intervalo (un dia, una semana o un mes). Los
 * extremos se recortan al periodo filtrado.
 */
public record ViajesPeriodoDto(
    LocalDate desde,
    LocalDate hasta,
    long viajes,
    BigDecimal pesoKg
) {}
