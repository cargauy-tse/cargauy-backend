package uy.carga.tse.logica.estadistica;

import java.math.BigDecimal;
import java.util.UUID;

/** Viajes finalizados de una empresa en un mes. */
public record FilaViajeMensualPublica(
    UUID empresaId,
    Integer anio,
    Integer mes,
    Long viajes,
    BigDecimal peso
) {}
