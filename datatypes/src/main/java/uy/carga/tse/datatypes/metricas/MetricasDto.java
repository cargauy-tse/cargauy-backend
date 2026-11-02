package uy.carga.tse.datatypes.metricas;

import java.time.Instant;
import java.util.List;

/**
 * Metricas de funcionamiento para el administrador.
 *
 * @param logica la instancia de la logica que atendio la request
 * @param ingesta una por instancia de ingesta que publico en Mongo; null si
 *     no se pudo leer Mongo
 */
public record MetricasDto(
    Instant generado,
    InstanciaMetricasDto logica,
    List<InstanciaMetricasDto> ingesta
) {}
