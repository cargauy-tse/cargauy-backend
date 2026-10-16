package uy.carga.tse.logica.pesaje;

import java.time.LocalDate;
import java.util.List;

/**
 * Puerto hacia el Sistema de Balanzas: comunicacion sincronica de tipo
 * request-response (R05). Las fechas son dias calendario en hora de Uruguay,
 * con el rango inclusivo en ambos extremos.
 * <p>
 * Si el sistema no responde (timeout, error de red, 5xx, respuesta ilegible o
 * circuit breaker abierto), las implementaciones lanzan
 * {@link uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException}
 * con {@code BALANZAS_NO_DISPONIBLE}: solo se degrada lo que depende de los
 * pesajes (AC10).
 */
public interface SistemaBalanzas {
    /** Si hay un sistema de balanzas configurado al que consultar. */
    boolean configurado();

    /** Pesajes de todos los vehiculos en el rango, ordenados por instante. */
    List<Pesaje> pesajes(LocalDate desde, LocalDate hasta);

    /** Pesajes de un vehiculo en el rango, ordenados por instante. */
    List<Pesaje> pesajesDe(String matricula, LocalDate desde, LocalDate hasta);
}
