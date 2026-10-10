package uy.carga.tse.logica.seguridad.gubuy;

/**
 * gub.uy no esta disponible (timeout, error de red, 5xx o circuit breaker abierto).
 * Se mapea a 503: el login con gub.uy queda degradado pero el resto del sistema sigue funcionando (AC10).
 */
public class GubUyUnavailableException extends RuntimeException {

    public GubUyUnavailableException(String message) {
        super(message);
    }

    public GubUyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
