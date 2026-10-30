package uy.carga.tse.datatypes.empresa;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;

public record DetalleEmpresaDto(
    UUID id,
    String nombre,
    String razonSocial,
    String numero,
    String direccion,
    String rubro,
    // Del que vence ultimo al que vence primero; vacia si no cargo ninguno
    List<DetallePermisoDto> permisos,
    // null si esta activa; si no, momento de la baja
    Instant fechaBaja
) {}
