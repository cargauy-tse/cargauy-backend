package uy.carga.tse.datatypes.publico;

import java.util.List;

/** Una estadistica publica desglosada por una dimension, con su total. */
public record TablaEstadisticaDto(
    List<CeldaEstadisticaDto> filas,
    CeldaEstadisticaDto total
) {}
