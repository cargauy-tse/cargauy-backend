package uy.carga.tse.datatypes.encargado;

import java.time.LocalDate;
import java.util.UUID;

/** Encargado de una empresa. El id es el del usuario. */
public record DetalleEncargadoDto(
    UUID id,
    String ci,
    String nombre,
    String apellido,
    String email,
    LocalDate fechaNacimiento
) {}
