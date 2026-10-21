package uy.carga.tse.datatypes.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El resto de los datos de la persona salen de la PDI. */
public record AgregarFuncionarioDto(@NotBlank @Size(max = 255) String ci) {}
