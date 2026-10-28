package uy.carga.tse.datatypes.publico;

import java.math.BigDecimal;

/**
 * Un valor publicado de una estadistica publica (una fila de una tabla o su
 * total). Si la celda no alcanza el umbral de empresas (AC05) se publica
 * suprimida: sin empresas, cantidad ni valor.
 */
public record CeldaEstadisticaDto(
    // Valor de la dimension (ej. el rubro, "2026-10" o el tipo de carga);
    // null en el total
    String clave,
    boolean suprimida,
    // Empresas distintas que aportan a la celda
    Long empresas,
    // Lo que se cuenta en la tabla (vehiculos, viajes, infracciones)
    Long cantidad,
    // Magnitud sumada, si la tabla tiene una (capacidad o peso, en kg)
    BigDecimal valor
) {}
