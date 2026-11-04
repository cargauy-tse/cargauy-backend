package uy.carga.tse.datatypes.tarea;

import java.time.LocalDate;
import java.util.List;

/**
 * Resumen de una corrida de la auditoria de pesajes.
 *
 * @param desde       primer dia auditado (el de el nodo que mas atras
 *                    hubo que auditar)
 * @param hasta       ultimo dia auditado, inclusive
 * @param pesajes     pesajes recibidos de los nodos de balanzas
 * @param sinVehiculo matriculas pesadas que no son de ningun vehiculo
 *                    registrado
 * @param excesos     vehiculo-dia con exceso de carga: infracciones
 *                    registradas o que ya existian
 * @param errores     excesos cuya infraccion no se pudo registrar
 * @param nodosSinRespuesta nodos de balanzas que no respondieron; sus dias
 *                    se auditan en una corrida siguiente
 */
public record ResultadoAuditoriaPesajeDto(
    LocalDate desde,
    LocalDate hasta,
    int pesajes,
    int sinVehiculo,
    int excesos,
    int errores,
    List<String> nodosSinRespuesta
) {}
