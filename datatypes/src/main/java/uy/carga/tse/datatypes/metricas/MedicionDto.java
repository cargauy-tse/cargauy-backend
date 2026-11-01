package uy.carga.tse.datatypes.metricas;

import java.util.Map;

/**
 * Foto de lo que proceso un componente (un consumidor de Kafka o la API)
 * desde que arranco la instancia. Los contadores son acumulados: vuelven a
 * cero si la instancia se reinicia.
 *
 * @param procesados unidades de trabajo terminadas bien: mensajes en los
 *     consumidores de la logica, eventos en la ingesta, requests en la API
 * @param descartados mensajes invalidos que se saltearon sin reintentar
 * @param errores fallas por tipo de excepcion (o por codigo HTTP en la API),
 *     incluidos los descartes
 * @param latenciaMs duracion de cada unidad de trabajo: un mensaje en la
 *     logica, un lote en la ingesta, una request en la API. Null sin muestras
 * @param demoraMs solo ingesta: del timestamp del evento a que quedo guardado
 *     en Mongo. Null sin muestras
 * @param lag mensajes del topico que faltan consumir en las particiones de
 *     esta instancia. Null si no se sabe (sin particiones asignadas todavia)
 */
public record MedicionDto(
    long procesados,
    long descartados,
    Map<String, Long> errores,
    LatenciaDto latenciaMs,
    LatenciaDto demoraMs,
    Long lag
) {}
