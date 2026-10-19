package uy.carga.tse.entidades.enums;

/**
 * Momento del viaje en que se registra un tipo de evento. Las reglas de alta
 * dependen solo de la etapa, no del tipo concreto.
 */
public enum EtapaEvento {
    // Abre el viaje (EventoInicio)
    APERTURA,
    // Entre el inicio y el fin (carga, descarga, incidente)
    DURANTE,
    // Cierra el viaje (EventoFin)
    CIERRE,
}
