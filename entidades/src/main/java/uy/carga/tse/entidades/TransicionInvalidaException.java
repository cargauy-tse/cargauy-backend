package uy.carga.tse.entidades;

import uy.carga.tse.entidades.enums.EstadoInfraccion;

/**
 * Se intento llevar una infraccion a un estado no previsto. La logica chequea
 * la transicion antes y responde con su propia excepcion de negocio; esta es
 * la ultima barrera, para que ningun camino pueda saltearse el ciclo de vida.
 */
public class TransicionInvalidaException extends IllegalStateException {

    public TransicionInvalidaException(
        EstadoInfraccion origen,
        EstadoInfraccion destino
    ) {
        super(
            "Transicion de infraccion no prevista: " + origen + " -> " + destino
        );
    }
}
