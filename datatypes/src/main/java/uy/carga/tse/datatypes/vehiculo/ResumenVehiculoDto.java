package uy.carga.tse.datatypes.vehiculo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ResumenVehiculoDto(
    UUID id,
    String matricula,
    String marca,
    String modelo,
    BigDecimal capacidad,
    UUID empresaId,
    LocalDate vencimientoItv,
    LocalDate vencimientoPnc,
    // Solo en los vehiculos disponibles para una guia: guias que ya tiene
    // asignadas en la fecha consultada. null en los listados de vehiculos
    Integer viajesEseDia
) {}
