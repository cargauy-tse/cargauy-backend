package uy.carga.tse.logica.tracking;

import java.time.Instant;

public record PosicionTracking(
    Instant timestamp,
    double longitud,
    double latitud
) {}
