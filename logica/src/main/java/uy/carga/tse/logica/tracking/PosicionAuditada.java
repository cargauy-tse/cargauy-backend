package uy.carga.tse.logica.tracking;

/**
 * Posicion de tracking con su distancia a la ruta esperada de la guia,
 * medida por PostGIS. Null si la guia no tiene ruta esperada.
 */
public record PosicionAuditada(
    PosicionTracking posicion,
    Double distanciaMetros
) {}
