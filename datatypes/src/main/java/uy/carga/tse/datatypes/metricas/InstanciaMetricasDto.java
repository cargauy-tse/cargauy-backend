package uy.carga.tse.datatypes.metricas;

import java.time.Instant;
import java.util.Map;

/**
 * Metricas de una instancia de WildFly.
 *
 * @param instancia nombre del host
 * @param inicio cuando arranco la instancia (los contadores cuentan desde ahi)
 * @param tomadaEn cuando se tomo la foto: ahora para la logica, la ultima
 *     publicacion en Mongo para la ingesta
 * @param mediciones por componente (grupo de consumidor, "api", "tracking")
 */
public record InstanciaMetricasDto(
    String instancia,
    EstadoInstancia estado,
    Instant inicio,
    Instant tomadaEn,
    Map<String, MedicionDto> mediciones
) {}
