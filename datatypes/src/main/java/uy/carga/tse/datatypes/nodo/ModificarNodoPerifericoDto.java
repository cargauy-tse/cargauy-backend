package uy.carga.tse.datatypes.nodo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Reemplaza el nombre y la URL de la API; el tipo no cambia. */
public record ModificarNodoPerifericoDto(
    @NotBlank
    @Size(max = 100)
    @Pattern(regexp = NodoPerifericoDtos.PATRON_NOMBRE)
    String nombre,
    @NotBlank @Size(max = 500) String urlApi
) {}
