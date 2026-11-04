package uy.carga.tse.logica.nodo;

import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion del cliente de la API de control de los nodos perifericos
 * (tracking y balanzas), leida de variables de entorno:
 * <ul>
 *   <li>{@code NODOS_PERIFERICOS_TOKEN}: token compartido que se manda en el
 *       header {@code x-admin-token} (el NODO_TOKEN de cada nodo). Los nodos
 *       de balanzas lo exigen tambien en {@code /pesajes}. Sin el, los
 *       pedidos van sin header y solo funcionan contra nodos que no lo
 *       exigen (desarrollo)</li>
 *   <li>{@code NODOS_PERIFERICOS_TIMEOUT_MS} (3000): tiempo maximo de
 *       conexion y de cada pedido de control</li>
 * </ul>
 * Se aceptan tambien los nombres anteriores, {@code NODOS_TRACKING_TOKEN} y
 * {@code NODOS_TRACKING_TIMEOUT_MS}, para no romper los despliegues que ya
 * los tienen; si estan los dos, gana el nuevo.
 * <p>
 * El intervalo de chequeo no va aca: lo edita el administrador (ver
 * {@code ConfiguracionSistema.intervaloChequeoNodos}).
 */
public record NodosPerifericosConfig(String token, Duration timeout) {
    public static NodosPerifericosConfig fromLookup(
        Function<String, String> entorno
    ) {
        return new NodosPerifericosConfig(
            texto(entorno, "NODOS_PERIFERICOS_TOKEN", "NODOS_TRACKING_TOKEN"),
            Duration.ofMillis(
                entero(
                    entorno,
                    "NODOS_PERIFERICOS_TIMEOUT_MS",
                    "NODOS_TRACKING_TIMEOUT_MS",
                    3000
                )
            )
        );
    }

    private static String texto(
        Function<String, String> entorno,
        String clave,
        String claveAnterior
    ) {
        String valor = texto(entorno, clave);
        return valor != null ? valor : texto(entorno, claveAnterior);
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
        String claveAnterior,
        int porDefecto
    ) {
        if (texto(entorno, clave) == null) {
            clave = claveAnterior;
        }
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
