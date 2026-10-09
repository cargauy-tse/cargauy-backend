package uy.carga.tse.logica.excepciones;

/** Base de los rechazos por falta de permisos (HTTP 403). */
public abstract class AccesoDenegadoException extends ExcepcionNegocio {

    protected AccesoDenegadoException(String mensaje) {
        super(mensaje);
    }
}
