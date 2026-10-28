package uy.carga.tse.datatypes.permiso;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.QueryParam;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Datos impresos en el permiso que el cliente quiere validar: el numero de la
 * empresa y el codigo de validacion.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ValidarPermisoParams {

    @QueryParam("numero")
    @NotBlank
    @Size(max = 255)
    private String numero;

    @QueryParam("codigo")
    @NotBlank
    @Size(max = 255)
    private String codigo;
}
