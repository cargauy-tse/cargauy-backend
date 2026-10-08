package uy.carga.tse.datatypes.error;

import java.util.List;

/**
 * Cuerpo de respuesta de todos los errores de la API.
 *
 * @param estado   codigo HTTP
 * @param mensaje  descripcion legible del error
 * @param detalles errores puntuales (ej. un campo invalido por elemento); puede ser vacio
 */
public record ErrorDto(int estado, String mensaje, List<String> detalles) {

  public ErrorDto(int estado, String mensaje) {
    this(estado, mensaje, List.of());
  }
}
