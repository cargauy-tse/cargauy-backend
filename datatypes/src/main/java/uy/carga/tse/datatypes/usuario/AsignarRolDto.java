package uy.carga.tse.datatypes.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record AsignarRolDto(
    @NotBlank String rol,
    // obligatoria para CHOFER y ENCARGADO_EMPRESA; prohibida para el resto
    UUID empresaId,
    // obligatoria para ADMINISTRADOR y AUTORIDAD si el usuario todavia no
    // tiene; prohibida en cualquier otro caso
    @Size(min = 8, max = 128) String contrasenia
) {
    @Override
    public String toString() {
        return "AsignarRolDto[rol=" + rol + ", empresaId=" + empresaId + "]";
    }
}
