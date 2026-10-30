package uy.carga.tse.datatypes.permiso;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.FormParam;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Datos de un permiso de una empresa, al crearlo o reemplazarlo, recibidos
 * como campos de un multipart (con {@code @BeanParam}). La fecha va en formato
 * ISO (yyyy-MM-dd).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DatosPermisoDto {

    @FormParam("codigoValidacion")
    @NotBlank
    @Size(max = 255)
    private String codigoValidacion;

    @FormParam("fechaVencimiento")
    @NotBlank
    private String fechaVencimiento;
}
