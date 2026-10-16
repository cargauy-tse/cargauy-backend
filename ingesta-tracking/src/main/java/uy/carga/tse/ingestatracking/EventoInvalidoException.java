package uy.carga.tse.ingestatracking;

/**
 * Mensaje de Kafka que no respeta el formato de evento de tracking. No tiene
 * sentido reintentarlo: se descarta.
 */
class EventoInvalidoException extends RuntimeException {

    EventoInvalidoException(String mensaje) {
        super(mensaje);
    }

    EventoInvalidoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
