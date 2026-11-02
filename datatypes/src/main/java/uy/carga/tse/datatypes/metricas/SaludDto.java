package uy.carga.tse.datatypes.metricas;

import java.util.Map;

/**
 * Resultado de un health check.
 *
 * @param estado UP si todos los chequeos dieron UP o NO_CONFIGURADO
 * @param chequeos por dependencia (postgres, mongo, kafka): UP, DOWN o
 *     NO_CONFIGURADO
 */
public record SaludDto(String estado, Map<String, String> chequeos) {
    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String NO_CONFIGURADO = "NO_CONFIGURADO";

    public boolean arriba() {
        return UP.equals(estado);
    }
}
