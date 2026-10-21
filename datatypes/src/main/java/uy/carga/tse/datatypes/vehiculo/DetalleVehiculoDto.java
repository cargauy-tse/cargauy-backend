package uy.carga.tse.datatypes.vehiculo;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;

public record DetalleVehiculoDto(
    UUID id,
    String matricula,
    String marca,
    String modelo,
    BigDecimal peso,
    BigDecimal capacidad,
    UUID empresaId,
    // null si el vehiculo todavia no cargo su ITV
    DetalleItvDto itv,
    // null si el vehiculo todavia no cargo su PNC
    DetallePncDto pnc,
    // Guias pendientes o en curso del vehiculo, de la mas reciente a la mas vieja
    List<ResumenGuiaDto> guias
) {}
