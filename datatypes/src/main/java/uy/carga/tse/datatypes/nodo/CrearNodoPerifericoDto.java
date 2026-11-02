package uy.carga.tse.datatypes.nodo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Alta de un nodo periferico. Para los de tracking, {@code nombre} tiene que
 * ser el mismo que el nodo manda en el campo proveedor de sus eventos
 * (variable TRACKING_PROVEEDOR del nodo).
 */
public record CrearNodoPerifericoDto(
    @NotBlank String tipo,
    @NotBlank
    @Size(max = 100)
    @Pattern(regexp = NodoPerifericoDtos.PATRON_NOMBRE)
    String nombre,
    @NotBlank @Size(max = 500) String urlApi
) {}
