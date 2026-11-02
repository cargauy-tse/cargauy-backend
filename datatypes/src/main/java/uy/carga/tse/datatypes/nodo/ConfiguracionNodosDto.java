package uy.carga.tse.datatypes.nodo;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Parametros del chequeo de estado de los nodos, editables por un
 * administrador sin redesplegar. El minimo es el tick del monitor: no tiene
 * sentido chequear mas seguido.
 */
public record ConfiguracionNodosDto(
    @NotNull @Min(10) @Max(3600) Long intervaloChequeoSegundos
) {}
