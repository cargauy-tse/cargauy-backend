package uy.carga.tse.datatypes.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Canje del ticket del login movil con gub.uy por el JWT de sesion.
 *
 * @param ticket   el que llego en el deep link ({@code #ticket=...})
 * @param verifier secreto de la app cuyo SHA-256 envio como challenge al
 *                 iniciar el login
 */
public record CanjearTicketDto(
    @NotBlank @Size(max = 128) String ticket,
    @NotBlank @Size(max = 128) String verifier
) {
    @Override
    public String toString() {
        return "CanjearTicketDto[<oculto>]";
    }
}
