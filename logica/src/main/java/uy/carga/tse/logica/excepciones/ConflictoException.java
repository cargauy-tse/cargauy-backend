package uy.carga.tse.logica.excepciones;

/**
 * La operacion choca con el estado actual de los datos: valor unico repetido,
 * entidad referenciada por otras, etc. (HTTP 409).
 */
public class ConflictoException extends ExcepcionNegocio {

    public ConflictoException(String mensaje) {
        super(mensaje);
    }

    public ConflictoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
