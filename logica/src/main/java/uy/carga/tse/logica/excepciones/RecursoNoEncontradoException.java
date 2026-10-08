package uy.carga.tse.logica.excepciones;

/** No existe la entidad pedida (HTTP 404). */
public class RecursoNoEncontradoException extends ExcepcionNegocio {

    public RecursoNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
