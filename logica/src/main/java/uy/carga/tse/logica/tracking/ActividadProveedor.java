package uy.carga.tse.logica.tracking;

import java.time.Instant;

/**
 * Actividad de un nodo de tracking segun los eventos guardados con su
 * proveedor: cuando se guardo el ultimo (null si nunca mando) y cuantos se
 * guardaron en la ultima hora.
 */
public record ActividadProveedor(
    Instant ultimaActividad,
    long eventosUltimaHora
) {}
