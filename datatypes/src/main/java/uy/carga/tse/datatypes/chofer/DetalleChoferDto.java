package uy.carga.tse.datatypes.chofer;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;

/** Chofer de una empresa. El id es el del usuario. */
public record DetalleChoferDto(
    UUID id,
    String ci,
    String nombre,
    String apellido,
    String email,
    LocalDate fechaNacimiento,
    List<ResumenGuiaDto> guias
) {}
