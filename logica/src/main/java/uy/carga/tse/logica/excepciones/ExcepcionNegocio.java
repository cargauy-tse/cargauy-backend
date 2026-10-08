package uy.carga.tse.logica.excepciones;

import jakarta.ejb.ApplicationException;

/**
 * Base de las excepciones de negocio lanzadas por los session beans.
 *
 * Al ser {@code @ApplicationException} el contenedor las deja pasar tal cual
 * (si no, las envuelve en EJBException) y hace rollback de la transaccion.
 * Las subclases heredan la anotacion.
 */
@ApplicationException(rollback = true)
public abstract class ExcepcionNegocio extends RuntimeException {

    protected ExcepcionNegocio(String mensaje) {
        super(mensaje);
    }

    protected ExcepcionNegocio(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
