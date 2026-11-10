package uy.carga.tse.datatypes.guia;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Recorrido real de una guia, segun las posiciones que reporto el Sistema de
 * Tracking. Las posiciones no se unen con una linea: unirlas en recta no
 * sigue las calles.
 *
 * @param distanciaKm distancia recorrida, sumando las rectas entre posiciones
 *     consecutivas
 * @param desde instante de la primera posicion
 * @param hasta instante de la ultima posicion
 * @param enCurso el viaje todavia no termino: van a seguir llegando
 *     posiciones
 * @param posiciones en orden
 */
public record RecorridoGuiaDto(
    BigDecimal distanciaKm,
    Instant desde,
    Instant hasta,
    boolean enCurso,
    List<PosicionRecorridoDto> posiciones
) {}
