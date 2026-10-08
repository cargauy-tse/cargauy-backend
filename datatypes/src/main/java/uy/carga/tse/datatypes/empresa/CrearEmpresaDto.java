package uy.carga.tse.datatypes.empresa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param rubro nombre de un valor del enum Rubro (se valida al convertir, el
 *              enum vive en entidades y este modulo no depende de ese)
 */
public record CrearEmpresaDto(
    @NotBlank @Size(max = 255) String nombre,
    @NotBlank @Size(max = 255) String razonSocial,
    @NotBlank @Size(max = 255) String numero,
    @NotBlank @Size(max = 255) String direccion,
    @NotBlank String rubro
) {}
