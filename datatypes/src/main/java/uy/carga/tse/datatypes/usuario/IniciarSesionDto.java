package uy.carga.tse.datatypes.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IniciarSesionDto(
    @NotBlank @Size(max = 255) String ci,
    @NotBlank @Size(max = 128) String contrasenia
) {
    @Override
    public String toString() {
        return "IniciarSesionDto[ci=" + ci + "]";
    }
}
