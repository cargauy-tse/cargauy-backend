package uy.carga.tse.logica.vehiculo;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Lo que la auditoria de pesajes necesita de un vehiculo, armado directamente
 * por la consulta (ver VehiculoRepositorio#pesosPorMatricula).
 *
 * @param peso      tara del vehiculo, en kg
 * @param capacidad capacidad maxima de carga declarada, en kg
 */
public record PesoVehiculo(
    UUID id,
    UUID empresaId,
    String matricula,
    BigDecimal peso,
    BigDecimal capacidad
) {}
