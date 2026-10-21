package uy.carga.tse.datatypes.chofer;

import java.util.UUID;

/** Chofer en el listado de una empresa. El id es el del usuario. */
public record ResumenChoferDto(
    UUID id,
    String ci,
    String nombre,
    String apellido
) {}
