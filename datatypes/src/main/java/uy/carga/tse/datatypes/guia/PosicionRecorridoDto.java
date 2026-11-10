package uy.carga.tse.datatypes.guia;

import java.time.Instant;

/**
 * Posicion reportada por el Sistema de Tracking durante el viaje.
 *
 * @param fueraDeRuta esta mas lejos de la ruta esperada que la tolerancia de
 *     desvio; false si la guia no tiene ruta esperada
 */
public record PosicionRecorridoDto(
    Instant timestamp,
    double latitud,
    double longitud,
    boolean fueraDeRuta
) {}
