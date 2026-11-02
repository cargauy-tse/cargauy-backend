package uy.carga.tse.logica.nodo;

import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion del cliente de la API de control de los nodos de tracking,
 * leida de variables de entorno:
 * <ul>
 *   <li>{@code NODOS_TRACKING_TOKEN}: token compartido que se manda en el
 *       header {@code x-admin-token} (el NODO_TOKEN de cada nodo). Sin el,
 *       los pedidos van sin header y solo funcionan contra nodos que no lo
 *       exigen (desarrollo)</li>
 *   <li>{@code NODOS_TRACKING_TIMEOUT_MS} (3000): tiempo maximo de conexion
 *       y de cada pedido</li>
 * </ul>
 * El intervalo de chequeo no va aca: lo edita el administrador (ver
 * {@code ConfiguracionSistema.intervaloChequeoNodos}).
 */
public record NodosTrackingConfig(String token, Duration timeout) {
    public static NodosTrackingConfig fromLookup(
        Function<String, String> entorno
    ) {
        return new NodosTrackingConfig(
            texto(entorno, "NODOS_TRACKING_TOKEN"),
            Duration.ofMillis(
                entero(entorno, "NODOS_TRACKING_TIMEOUT_MS", 3000)
            )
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
