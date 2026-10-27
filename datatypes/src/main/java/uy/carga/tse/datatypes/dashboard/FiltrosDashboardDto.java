package uy.carga.tse.datatypes.dashboard;

import java.time.LocalDate;
import java.util.List;

/** Filtros con los que se calculo el dashboard (con los valores por defecto ya resueltos). */
public record FiltrosDashboardDto(
    LocalDate desde,
    LocalDate hasta,
    // Vacio: todos los tipos de carga
    List<String> tiposCarga,
    // null: sin filtro por zona de origen
    ZonaDto zonaOrigen,
    // null: sin filtro por zona de destino
    ZonaDto zonaDestino
) {}
