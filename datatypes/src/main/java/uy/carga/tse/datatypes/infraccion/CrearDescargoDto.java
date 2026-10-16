package uy.carga.tse.datatypes.infraccion;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CrearDescargoDto(
    @NotBlank @Size(max = 5000) String descripcion
) {}
