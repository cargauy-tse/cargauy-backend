package uy.carga.tse.datatypes.evento;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CoordenadaDto;

public record CrearEventoDescargaDto(
    @NotNull UUID id,
    @NotNull Instant timestamp,
    // Peso descargado, en kg
    @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal peso,
    // Donde ocurrio, si el dispositivo la tenia
    @Valid CoordenadaDto ubicacion
) implements CrearEventoViajeDto {}
