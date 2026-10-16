package uy.carga.tse.logica.pesaje;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Pesaje registrado por una balanza de peaje, tal como lo devuelve el Sistema
 * de Balanzas. No se guarda en la base de carga.uy (ver 7.7 del documento de
 * arquitectura).
 *
 * @param matricula matricula del vehiculo pesado, como la informa la balanza
 * @param timestamp instante del pesaje
 * @param peso      peso total registrado (vehiculo mas carga), en kg
 */
public record Pesaje(String matricula, Instant timestamp, BigDecimal peso) {}
