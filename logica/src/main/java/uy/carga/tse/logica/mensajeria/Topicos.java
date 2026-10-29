package uy.carga.tse.logica.mensajeria;

/**
 * Topicos de Kafka de la logica. Los crea kafka-init (docker-compose.yml): el
 * broker no crea topicos solo, asi que un nombre nuevo hay que agregarlo ahi.
 */
public final class Topicos {

    public static final String VIAJE_FINALIZADO = "viaje-finalizado";

    public static final String INFRACCION_CONFIRMADA = "infraccion-confirmada";

    private Topicos() {}
}
