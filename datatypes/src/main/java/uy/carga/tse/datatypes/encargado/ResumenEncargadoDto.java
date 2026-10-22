package uy.carga.tse.datatypes.encargado;

import java.util.UUID;

public record ResumenEncargadoDto(
    UUID id,
    String ci,
    String nombre,
    String apellido
) {}
