package uy.carga.tse.datatypes.evento;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public record CrearEventoInicioDto(
    @NotNull UUID id,
    @NotNull Instant timestamp
) implements CrearEventoViajeDto {}
