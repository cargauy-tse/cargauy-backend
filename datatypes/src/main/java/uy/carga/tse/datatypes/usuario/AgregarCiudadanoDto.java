package uy.carga.tse.datatypes.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** El resto de los datos de la persona salen de la PDI. */
public record AgregarCiudadanoDto(
    // CHOFER o ENCARGADO_EMPRESA
    @NotBlank String rol,
    @NotBlank @Size(max = 255) String ci,
    @NotNull UUID empresaId
) {}
