package uy.carga.tse.datatypes.tarea;

import java.time.Instant;

/**
 * Resumen de una corrida de la auditoria de tracking.
 *
 * @param desde                     inicio de la ventana auditada (segun el
 *                                  momento en que se guardo cada evento)
 * @param hasta                     fin de la ventana, exclusive
 * @param matriculasConActividad    matriculas con eventos en la ventana
 * @param viajesSinGuia             infracciones VIAJE_SIN_GUIA nuevas
 * @param sinHabilitacionVigente    infracciones
 *                                  VEHICULO_SIN_HABILITACION_VIGENTE nuevas
 * @param matriculasNoIdentificadas matriculas sin vehiculo vistas por
 *                                  primera vez
 */
public record ResultadoAuditoriaTrackingDto(
    Instant desde,
    Instant hasta,
    int matriculasConActividad,
    int viajesSinGuia,
    int sinHabilitacionVigente,
    int matriculasNoIdentificadas
) {}
