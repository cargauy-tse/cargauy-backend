package uy.carga.tse.datatypes.evento;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public record CrearEventoIncidenteDto(
    @NotNull UUID id,
    @NotNull Instant timestamp,
    @NotBlank @Size(max = 5000) String descripcion
) implements CrearEventoViajeDto {}
