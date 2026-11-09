package uy.carga.tse.logica.estadistica;

import java.math.BigDecimal;
import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoCarga;

/** Viajes finalizados de una empresa con un tipo de carga. */
public record FilaViajeTipoCargaPublica(
    UUID empresaId,
    TipoCarga tipoCarga,
    Long viajes,
    BigDecimal peso
) {}
