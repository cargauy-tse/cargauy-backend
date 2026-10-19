package uy.carga.tse.datatypes.evento;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CrearEventoDescargaDto(
    @NotNull UUID id,
    @NotNull Instant timestamp,
    // Peso descargado, en kg
    @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal peso
) implements CrearEventoViajeDto {}
