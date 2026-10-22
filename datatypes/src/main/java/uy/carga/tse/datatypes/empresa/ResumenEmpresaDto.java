package uy.carga.tse.datatypes.empresa;

import java.time.Instant;
import java.util.UUID;

public record ResumenEmpresaDto(
    UUID id,
    String nombre,
    String razonSocial,
    String numero,
    String rubro,
    // null si esta activa; si no, momento de la baja
    Instant fechaBaja
) {}
