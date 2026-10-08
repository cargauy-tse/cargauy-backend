package uy.carga.tse.datatypes.usuario;

import java.util.UUID;

public record ResumenUsuarioDto(
    UUID id,
    String ci,
    String nombre,
    String apellido
) {}
