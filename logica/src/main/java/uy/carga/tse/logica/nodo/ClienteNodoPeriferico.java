package uy.carga.tse.logica.nodo;

import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/**
 * API de control de un nodo periferico: {@code GET /estado},
 * {@code POST /encender} y {@code POST /apagar}. La exponen igual los nodos
 * de tracking (repo sistema-tracking) y los de balanzas (repo
 * sistema-balanzas). Es un canal de control aparte de los datos: los eventos
 * de tracking siguen llegando solo por Kafka y los pesajes se piden por
 * {@code GET /pesajes} (ver {@code SistemaBalanzasHttp}).
 * <p>
 * Cualquier falla (timeout, red, HTTP distinto de 200, respuesta ilegible)
 * es {@link ServicioNoDisponibleException} con NODO_PERIFERICO_SIN_RESPUESTA.
 */
public interface ClienteNodoPeriferico {
    RespuestaNodoPeriferico estado(String urlApi);

    RespuestaNodoPeriferico encender(String urlApi);

    RespuestaNodoPeriferico apagar(String urlApi);
}
