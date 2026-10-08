package uy.carga.tse.datatypes.usuario;

import java.time.LocalDate;
import java.util.UUID;

public record DetalleUsuarioDto(
    UUID id,
    String ci,
    String nombre,
    String apellido,
    String email,
    LocalDate fechaNacimiento
) {}
