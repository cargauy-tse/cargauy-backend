package uy.carga.tse.logica.excepciones;

/**
 * Un dato de entrada no cumple una regla de negocio (valor de enum invalido,
 * etc.) (HTTP 400).
 */
public class ValidacionNegocioException extends ExcepcionNegocio {

    public ValidacionNegocioException(String mensaje) {
        super(mensaje);
    }
}
