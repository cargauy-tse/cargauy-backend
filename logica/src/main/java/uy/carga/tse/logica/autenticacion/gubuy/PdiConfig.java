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
 *   <li>{@code PDI_USUARIO} y {@code PDI_CLAVE}: credenciales WS-Security (UsernameToken con
 *       PasswordText) que se mandan en cada pedido. Van las dos o ninguna</li>
 *   <li>{@code PDI_PERMITIR_HTTP} (false): permite mandar las credenciales por {@code http}.
 *       Con PasswordText la clave viaja en claro dentro del mensaje, asi que fuera de
 *       desarrollo la PDI tiene que ser {@code https}</li>
 * </ul>
 * Un valor mal escrito falla al desplegar, igual que el resto de la configuracion.
 */
public record PdiConfig(
    String url,
    Duration connectTimeout,
    Duration requestTimeout,
    int intentos,
    int breakerFailureThreshold,
    Duration breakerOpenDuration,
    String usuario,
    String clave
) {
    /** Hay una PDI real a la que llamar. */
    public boolean configurada() {
        return url != null;
    }

    /** Hay que mandar el encabezado WS-Security con las credenciales. */
    public boolean conCredenciales() {
        return usuario != null;
    }

    /** Sin la clave: el toString de un record muestra todos los campos y terminaria en los logs. */
    @Override
    public String toString() {
        return (
            "PdiConfig[url=" +
            url +
            ", connectTimeout=" +
            connectTimeout +
            ", requestTimeout=" +
            requestTimeout +
            ", intentos=" +
            intentos +
            ", breakerFailureThreshold=" +
            breakerFailureThreshold +
            ", breakerOpenDuration=" +
            breakerOpenDuration +
            ", usuario=" +
            usuario +
            ", clave=" +
            (clave == null ? null : "****") +
            "]"
        );
    }

    public static PdiConfig fromEnv() {
        return fromLookup(System::getenv);
    }

    static PdiConfig fromLookup(Function<String, String> entorno) {
        String url = texto(entorno, "PDI_URL");
        String usuario = texto(entorno, "PDI_USUARIO");
        // la clave no se recorta: un espacio al borde es parte de ella
        String clave = entorno.apply("PDI_CLAVE");
        if (clave != null && clave.isBlank()) {
            clave = null;
        }
        boolean permitirHttp = booleano(entorno, "PDI_PERMITIR_HTTP");
        if ((usuario == null) != (clave == null)) {
            throw new IllegalStateException(
                "PDI_USUARIO y PDI_CLAVE van juntas: falta una de las dos"
            );
        }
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
            if (usuario != null && "http".equals(esquema) && !permitirHttp) {
                throw new IllegalStateException(
                    "Con PDI_USUARIO la PDI_URL tiene que ser https: la clave " +
                        "viaja en claro (PDI_PERMITIR_HTTP=true solo en desarrollo)"
                );
            }
        }
        return new PdiConfig(
            url,
            Duration.ofMillis(entero(entorno, "PDI_CONNECT_TIMEOUT_MS", 2000)),
            Duration.ofMillis(entero(entorno, "PDI_REQUEST_TIMEOUT_MS", 3000)),
            entero(entorno, "PDI_INTENTOS", 2),
            entero(entorno, "PDI_BREAKER_FALLAS", 5),
            Duration.ofSeconds(entero(entorno, "PDI_BREAKER_SEGUNDOS", 30)),
            usuario,
            clave
        );
    }

    private static String texto(
        Function<String, String> entorno,
        String clave
    ) {
        String valor = entorno.apply(clave);
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private static boolean booleano(
        Function<String, String> entorno,
        String clave
    ) {
        String valor = texto(entorno, clave);
        if (valor == null || valor.equalsIgnoreCase("false")) {
            return false;
        }
        if (valor.equalsIgnoreCase("true")) {
            return true;
        }
        throw new IllegalStateException(clave + " debe ser true o false");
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
