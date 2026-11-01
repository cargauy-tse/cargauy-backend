package uy.carga.tse.datatypes.tarea;

import java.time.LocalDate;

/**
 * Resumen de una corrida de la auditoria de pesajes.
 *
 * @param desde       primer dia auditado
 * @param hasta       ultimo dia auditado, inclusive
 * @param pesajes     pesajes recibidos del Sistema de Balanzas
 * @param sinVehiculo matriculas pesadas que no son de ningun vehiculo
 *                    registrado
 * @param excesos     vehiculo-dia con exceso de carga: infracciones
 *                    registradas o que ya existian
 * @param errores     excesos cuya infraccion no se pudo registrar
 */
public record ResultadoAuditoriaPesajeDto(
    LocalDate desde,
    LocalDate hasta,
    int pesajes,
    int sinVehiculo,
    int excesos,
    int errores
) {}
