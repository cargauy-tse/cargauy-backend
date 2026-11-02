package uy.carga.tse.datatypes.metricas;

/** Si la foto de metricas de una instancia es reciente. */
public enum EstadoInstancia {
    /** La foto es reciente: la instancia esta publicando. */
    UP,
    /** Hace rato que no publica: probablemente esta caida o trancada. */
    STALE,
}
