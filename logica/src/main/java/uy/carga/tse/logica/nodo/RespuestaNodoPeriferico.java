package uy.carga.tse.logica.nodo;

import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;

/**
 * Lo que informa un nodo periferico por su API de control: su nombre (en los
 * de tracking, el proveedor de sus eventos) y si esta encendido o apagado.
 */
public record RespuestaNodoPeriferico(
    String nombre,
    EstadoNodoPeriferico estado
) {}
