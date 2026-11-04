package uy.carga.tse.logica.pesaje;

import java.time.LocalDate;
import java.util.List;
import uy.carga.tse.entidades.NodoPeriferico;

/**
 * Puerto hacia el Sistema de Balanzas: comunicacion sincronica de tipo
 * request-response (R05). Puede haber varios nodos de balanzas (los registra
 * el administrador en la pagina de nodos perifericos). Las fechas son dias
 * calendario en hora de Uruguay, con el rango inclusivo en ambos extremos.
 * <p>
 * Un nodo no responde si hay timeout, error de red, HTTP distinto de 200 (un
 * nodo apagado responde 503), respuesta ilegible o su circuit breaker esta
 * abierto. Un nodo caido no impide consultar a los demas (AC10): lo que se
 * degrada es solo lo que dependia de sus pesajes, y quien consulta decide que
 * hacer con los que faltaron.
 */
public interface SistemaBalanzas {
    /** Nodos de balanzas registrados, por nombre. */
    List<NodoPeriferico> nodos();

    /** Si hay al menos un nodo de balanzas registrado al que consultar. */
    default boolean configurado() {
        return !nodos().isEmpty();
    }

    /**
     * Pesajes de todos los vehiculos que informa un nodo en el rango,
     * marcados con su nombre.
     *
     * @throws uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException
     *         BALANZAS_NO_DISPONIBLE si el nodo no responde
     */
    List<Pesaje> pesajesDelNodo(
        NodoPeriferico nodo,
        LocalDate desde,
        LocalDate hasta
    );

    /**
     * Pesajes de un vehiculo en el rango, en todos los nodos que respondan.
     *
     * @throws uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException
     *         BALANZAS_NO_DISPONIBLE si no hay nodos registrados o no
     *         respondio ninguno
     */
    ConsultaPesajes pesajesDe(
        String matricula,
        LocalDate desde,
        LocalDate hasta
    );
}
