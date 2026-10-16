package uy.carga.tse.datatypes.infraccion;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResolverInfraccionDto(
    // CONFIRMAR o DESESTIMAR
    @NotBlank String decision,
    @NotBlank @Size(max = 5000) String fundamento
) {}
