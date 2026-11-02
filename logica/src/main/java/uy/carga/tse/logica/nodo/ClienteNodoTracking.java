package uy.carga.tse.logica.nodo;

import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/**
 * API de control de un nodo de tracking (repo sistema-tracking):
 * {@code GET /estado}, {@code POST /encender} y {@code POST /apagar}. Es un
 * canal de control aparte: los eventos siguen llegando solo por Kafka.
 * <p>
 * Cualquier falla (timeout, red, HTTP distinto de 200, respuesta ilegible)
 * es {@link ServicioNoDisponibleException} con NODO_PERIFERICO_SIN_RESPUESTA.
 */
public interface ClienteNodoTracking {
    RespuestaNodoTracking estado(String urlApi);

    RespuestaNodoTracking encender(String urlApi);

    RespuestaNodoTracking apagar(String urlApi);
}
