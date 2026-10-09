package uy.carga.tse.logica.excepciones;

/** Base de los fallos de autenticacion de una request (HTTP 401). */
public abstract class NoAutenticadoException extends ExcepcionNegocio {

    protected NoAutenticadoException(String mensaje) {
        super(mensaje);
    }

    protected NoAutenticadoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
