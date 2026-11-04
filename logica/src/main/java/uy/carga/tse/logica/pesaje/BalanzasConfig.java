package uy.carga.tse.logica.pesaje;

import java.time.Duration;
import java.util.function.Function;

/**
 * Configuracion de la integracion con el Sistema de Balanzas y de la
 * auditoria diaria de pesajes, leida de variables de entorno. Todas son
 * opcionales.
 * <p>
 * Los nodos de balanzas (sus URL) no van aca: los registra el administrador
 * en la pagina de nodos perifericos (tabla {@code nodos_perifericos}, tipo
 * BALANZAS) y se pueden agregar o sacar sin redesplegar. Sin ningun nodo
 * registrado, el cliente falla con BALANZAS_NO_DISPONIBLE y la auditoria no
 * corre. El token que se manda a los nodos es el de la API de control
 * ({@code NODOS_PERIFERICOS_TOKEN}, ver {@code NodosPerifericosConfig}).
 * <ul>
 *   <li>{@code BALANZAS_CONNECT_TIMEOUT_MS} (2000): tiempo maximo para
 *       conectar</li>
 *   <li>{@code BALANZAS_REQUEST_TIMEOUT_MS} (5000): tiempo maximo de cada
 *       pedido completo (una pagina)</li>
 *   <li>{@code BALANZAS_INTENTOS} (3): intentos por pagina; la consulta es de
 *       solo lectura, asi que reintentar es seguro</li>
 *   <li>{@code BALANZAS_BREAKER_FALLAS} (5): fallas consecutivas de un nodo
 *       que abren su circuit breaker (hay uno por nodo)</li>
 *   <li>{@code BALANZAS_BREAKER_SEGUNDOS} (60): cuanto tiempo queda abierto
 *       antes de probar de nuevo</li>
 *   <li>{@code AUDITORIA_PESAJE_DIAS_INICIALES} (7): dias hacia atras que
 *       audita la primera corrida, cuando todavia no hay una ultima
 *       ejecucion</li>
 * </ul>
 * Un valor mal escrito falla al desplegar, igual que el resto de la
 * configuracion. {@code BALANZAS_URL} ya no se usa: si quedo definida, se
 * avisa en el log al arrancar.
 */
public record BalanzasConfig(
    Duration connectTimeout,
    Duration requestTimeout,
    int intentos,
    int breakerFallas,
    Duration breakerAbierto,
    int diasIniciales
) {
    public static BalanzasConfig fromLookup(Function<String, String> entorno) {
        return new BalanzasConfig(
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
