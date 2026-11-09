package uy.carga.tse.datatypes.vehiculo;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Pesaje de un vehiculo en una balanza de peaje.
 *
 * @param timestamp instante del pesaje
 * @param peso      peso total registrado (vehiculo mas carga), en kg
 * @param balanza   nombre del nodo de balanzas que lo informo
 */
public record PesajeVehiculoDto(
    Instant timestamp,
    BigDecimal peso,
    String balanza
) {}
