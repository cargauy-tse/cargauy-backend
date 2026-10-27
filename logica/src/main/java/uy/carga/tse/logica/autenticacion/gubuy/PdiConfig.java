package uy.carga.tse.logica.autenticacion.gubuy;

import java.net.URI;
import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion del cliente de la PDI, leida de variables de entorno. Todas son opcionales:
 * sin {@code PDI_URL} no hay PDI real y se usa la simulada por variable de entorno
 * ({@link PersonasPdiSimulada}).
 * <ul>
 *   <li>{@code PDI_URL}: endpoint SOAP del nodo PDI, p. ej. {@code http://localhost:3000/ServicioBasicoInformacion}</li>
 *   <li>{@code PDI_CONNECT_TIMEOUT_MS} (2000): tiempo maximo para conectar</li>
 *   <li>{@code PDI_REQUEST_TIMEOUT_MS} (3000): tiempo maximo de cada pedido completo</li>
 *   <li>{@code PDI_INTENTOS} (2): intentos por consulta; la consulta es de solo lectura, asi que reintentar es seguro</li>
 *   <li>{@code PDI_BREAKER_FALLAS} (5): fallas consecutivas que abren el circuit breaker</li>
 *   <li>{@code PDI_BREAKER_SEGUNDOS} (30): cuanto tiempo queda abierto antes de probar de nuevo</li>
 * </ul>
 * Un valor mal escrito falla al desplegar, igual que el resto de la configuracion.
 */
public record PdiConfig(
    String url,
    Duration connectTimeout,
    Duration requestTimeout,
    int intentos,
    int breakerFailureThreshold,
    Duration breakerOpenDuration
) {
    /** Hay una PDI real a la que llamar. */
    public boolean configurada() {
        return url != null;
    }

    public static PdiConfig fromEnv() {
        return fromLookup(System::getenv);
    }

    static PdiConfig fromLookup(Function<String, String> entorno) {
        String url = texto(entorno, "PDI_URL");
        if (url != null) {
            url = url.replaceAll("/+$", "");
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("PDI_URL no es una URL valida");
            }
            String esquema = uri.getScheme();
            if (
                uri.getHost() == null ||
                !("http".equals(esquema) || "https".equals(esquema))
            ) {
                throw new IllegalStateException(
                    "PDI_URL debe ser una URL http o https"
                );
            }
        }
        return new PdiConfig(
            url,
            Duration.ofMillis(entero(entorno, "PDI_CONNECT_TIMEOUT_MS", 2000)),
            Duration.ofMillis(entero(entorno, "PDI_REQUEST_TIMEOUT_MS", 3000)),
            entero(entorno, "PDI_INTENTOS", 2),
            entero(entorno, "PDI_BREAKER_FALLAS", 5),
            Duration.ofSeconds(entero(entorno, "PDI_BREAKER_SEGUNDOS", 30))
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
