package uy.carga.tse.logica.pesaje;

import java.net.URI;
import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion de la integracion con el Sistema de Balanzas y de la
 * auditoria periodica de pesajes, leida de variables de entorno. Todas son
 * opcionales: sin {@code BALANZAS_URL} no hay sistema de balanzas, el cliente
 * falla con BALANZAS_NO_DISPONIBLE y la auditoria no se programa.
 * <ul>
 *   <li>{@code BALANZAS_URL}: URL base del nodo, sin /pesajes, p. ej.
 *       {@code http://host.docker.internal:3000}</li>
 *   <li>{@code BALANZAS_CONNECT_TIMEOUT_MS} (2000): tiempo maximo para
 *       conectar</li>
 *   <li>{@code BALANZAS_REQUEST_TIMEOUT_MS} (5000): tiempo maximo de cada
 *       pedido completo (una pagina)</li>
 *   <li>{@code BALANZAS_INTENTOS} (3): intentos por pagina; la consulta es de
 *       solo lectura, asi que reintentar es seguro</li>
 *   <li>{@code BALANZAS_BREAKER_FALLAS} (5): fallas consecutivas que abren el
 *       circuit breaker</li>
 *   <li>{@code BALANZAS_BREAKER_SEGUNDOS} (60): cuanto tiempo queda abierto
 *       antes de probar de nuevo</li>
 *   <li>{@code AUDITORIA_PESAJE_MINUTOS} (60): cada cuanto corre la
 *       auditoria de pesajes</li>
 *   <li>{@code AUDITORIA_PESAJE_DIAS_INICIALES} (7): dias hacia atras que
 *       audita la primera corrida, cuando todavia no hay una ultima
 *       ejecucion</li>
 * </ul>
 * Un valor mal escrito falla al desplegar, igual que el resto de la
 * configuracion.
 */
public record BalanzasConfig(
    String url,
    Duration connectTimeout,
    Duration requestTimeout,
    int intentos,
    int breakerFallas,
    Duration breakerAbierto,
    Duration intervaloAuditoria,
    int diasIniciales
) {
    /** Hay un sistema de balanzas al que llamar. */
    public boolean configurado() {
        return url != null;
    }

    public static BalanzasConfig fromLookup(Function<String, String> entorno) {
        String url = texto(entorno, "BALANZAS_URL");
        if (url != null) {
            url = url.replaceAll("/+$", "");
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                    "BALANZAS_URL no es una URL valida"
                );
            }
            String esquema = uri.getScheme();
            if (
                uri.getHost() == null ||
                !("http".equals(esquema) || "https".equals(esquema))
            ) {
                throw new IllegalStateException(
                    "BALANZAS_URL debe ser una URL http o https"
                );
            }
        }
        return new BalanzasConfig(
            url,
            Duration.ofMillis(
                entero(entorno, "BALANZAS_CONNECT_TIMEOUT_MS", 2000)
            ),
            Duration.ofMillis(
                entero(entorno, "BALANZAS_REQUEST_TIMEOUT_MS", 5000)
            ),
            entero(entorno, "BALANZAS_INTENTOS", 3),
            entero(entorno, "BALANZAS_BREAKER_FALLAS", 5),
            Duration.ofSeconds(
                entero(entorno, "BALANZAS_BREAKER_SEGUNDOS", 60)
            ),
            Duration.ofMinutes(entero(entorno, "AUDITORIA_PESAJE_MINUTOS", 60)),
            entero(entorno, "AUDITORIA_PESAJE_DIAS_INICIALES", 7)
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
