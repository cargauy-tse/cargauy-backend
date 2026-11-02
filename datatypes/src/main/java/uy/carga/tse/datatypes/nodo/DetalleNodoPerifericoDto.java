package uy.carga.tse.datatypes.nodo;

import java.time.Instant;
import java.util.UUID;

/**
 * Nodo periferico con su ultimo estado conocido. {@code ultimaActividad} y
 * {@code eventosUltimaHora} salen de los eventos de tracking guardados con
 * ese proveedor; son null en los nodos que no son de tracking.
 */
public record DetalleNodoPerifericoDto(
    UUID id,
    String tipo,
    String nombre,
    String urlApi,
    String estado,
    Instant ultimoChequeo,
    String ultimoError,
    Instant ultimaActividad,
    Long eventosUltimaHora,
    Instant creado
) {}
