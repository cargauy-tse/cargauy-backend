package uy.carga.tse.logica.nodo;

import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;

/**
 * Lo que informa un nodo de tracking por su API de control: su nombre (el
 * proveedor de sus eventos) y si esta encendido o apagado.
 */
public record RespuestaNodoTracking(
    String nombre,
    EstadoNodoPeriferico estado
) {}
