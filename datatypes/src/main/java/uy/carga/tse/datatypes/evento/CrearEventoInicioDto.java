package uy.carga.tse.datatypes.evento;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CoordenadaDto;

public record CrearEventoInicioDto(
    @NotNull UUID id,
    @NotNull Instant timestamp,
    // Donde ocurrio, si el dispositivo la tenia
    @Valid CoordenadaDto ubicacion
) implements CrearEventoViajeDto {}
