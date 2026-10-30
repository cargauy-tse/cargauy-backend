package uy.carga.tse.datatypes.infraccion;

import java.util.UUID;

/** Usuario que presento un descargo o resolvio una infraccion. */
public record AutorDto(UUID id, String nombre, String apellido, String ci) {}
