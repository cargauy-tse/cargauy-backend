package uy.carga.tse.datatypes.guia;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ResumenGuiaFuncionarioDto(
    UUID id,
    UUID empresaId,
    String empresaNombre,
    String rubroCliente,
    String tipoCarga,
    BigDecimal pesoCarga,
    LocalDate fecha,
    String origen,
    String destino,
    String estado,
    // null si la guia no tiene vehiculo asignado
    UUID vehiculoId,
    // Id del usuario chofer; null si la guia no tiene chofer asignado
    UUID choferId,
    // null si la guia no tiene vehiculo asignado
    String vehiculoMatricula,
    // null si la guia no tiene chofer asignado
    String choferNombre,
    String choferApellido
) {}
