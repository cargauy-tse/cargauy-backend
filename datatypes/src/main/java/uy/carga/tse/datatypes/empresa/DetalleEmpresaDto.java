package uy.carga.tse.datatypes.empresa;

import java.util.UUID;

public record DetalleEmpresaDto(
    UUID id,
    String nombre,
    String razonSocial,
    String numero,
    String direccion,
    String rubro
) {}
