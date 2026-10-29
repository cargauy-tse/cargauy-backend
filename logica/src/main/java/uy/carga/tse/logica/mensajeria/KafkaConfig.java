package uy.carga.tse.logica.mensajeria;

import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion de la mensajeria con Kafka, leida de variables de entorno.
 * Todas son opcionales: sin {@code KAFKA_BOOTSTRAP_SERVERS} los mensajes se
 * acumulan en la outbox (ver {@link PublicadorMensajes}) y no se consume
 * nada; se publican cuando se configure.
 * <ul>
 *   <li>{@code KAFKA_BOOTSTRAP_SERVERS}: servidores del broker, p. ej.
 *       {@code kafka:9092} (listener INTERNAL)</li>
 *   <li>{@code KAFKA_PUBLICACION_SEGUNDOS} (5): cada cuanto se publican los
 *       mensajes pendientes de la outbox</li>
 *   <li>{@code KAFKA_REINTENTO_SEGUNDOS} (30): cuanto espera un consumidor
 *       para volver a procesar un lote que fallo</li>
 * </ul>
 * Un valor mal escrito falla al desplegar, igual que el resto de la
 * configuracion.
 */
public record KafkaConfig(
    String servidores,
    Duration intervaloPublicacion,
    Duration esperaReintento
) {
    /** Hay un broker al que publicar y del que consumir. */
    public boolean configurado() {
        return servidores != null;
    }

    public static KafkaConfig fromLookup(Function<String, String> entorno) {
        return new KafkaConfig(
            texto(entorno, "KAFKA_BOOTSTRAP_SERVERS"),
            Duration.ofSeconds(
                entero(entorno, "KAFKA_PUBLICACION_SEGUNDOS", 5)
            ),
            Duration.ofSeconds(entero(entorno, "KAFKA_REINTENTO_SEGUNDOS", 30))
        );
    }

    private static String texto(
        Function<String, String> entorno,
        String clave
    ) {
        String valor = entorno.apply(clave);
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private static int entero(
        Function<String, String> entorno,
        String clave,
        int porDefecto
    ) {
        String valor = texto(entorno, clave);
        if (valor == null) {
            return porDefecto;
        }
        int n;
        try {
            n = Integer.parseInt(valor);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                clave + " debe ser un entero positivo"
            );
        }
        if (n < 1) {
            throw new IllegalStateException(
                clave + " debe ser un entero positivo"
            );
        }
        return n;
    }
}
