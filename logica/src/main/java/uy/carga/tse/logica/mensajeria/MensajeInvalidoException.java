package uy.carga.tse.logica.mensajeria;

import jakarta.ejb.ApplicationException;

/**
 * El mensaje no se puede procesar nunca (formato invalido, o datos que no
 * cumplen las precondiciones): el consumidor lo descarta en vez de
 * reintentarlo, porque reintentarlo trancaria la particion para siempre.
 * <p>
 * Es de aplicacion para que, si la lanza un EJB, llegue tal cual al
 * consumidor y no envuelta en una EJBException.
 */
@ApplicationException
public class MensajeInvalidoException extends RuntimeException {

    public MensajeInvalidoException(String mensaje) {
        super(mensaje);
    }

    public MensajeInvalidoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
