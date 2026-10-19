package uy.carga.tse.datatypes.chofer;

import java.util.UUID;

public record ResumenChoferDto(
    UUID id,
    String ci,
    String nombre,
    String apellido,
    int viajesEseDia
) {}
