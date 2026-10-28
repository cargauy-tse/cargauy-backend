package uy.carga.tse.logica.estadistica;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoCarga;

/** Viajes finalizados de una empresa en un dia y tipo de carga. */
public record FilaViajePublica(
    UUID empresaId,
    LocalDate fecha,
    TipoCarga tipoCarga,
    Long viajes,
    BigDecimal peso
) {}
