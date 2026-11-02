package uy.carga.tse.datatypes.metricas;

/**
 * Percentiles de una ventana de duraciones recientes, en milisegundos.
 *
 * @param muestras cuantas duraciones hay en la ventana
 */
public record LatenciaDto(
    long muestras,
    double p50,
    double p95,
    double p99,
    double max
) {}
