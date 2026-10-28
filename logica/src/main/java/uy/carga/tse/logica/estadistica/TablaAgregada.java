package uy.carga.tse.logica.estadistica;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import uy.carga.tse.datatypes.publico.CeldaEstadisticaDto;
import uy.carga.tse.datatypes.publico.TablaEstadisticaDto;

/**
 * Acumula una estadistica por una dimension, recordando que empresas aportan a
 * cada celda, y la publica respetando el umbral de agregacion (AC05):
 * <ul>
 * <li>Supresion primaria: una celda con datos de menos de {@code umbral}
 * empresas se publica suprimida. Las celdas vacias (cero empresas) se
 * publican: un cero no identifica a nadie.</li>
 * <li>Supresion secundaria: como el total se publica, una celda suprimida
 * sola se podria despejar restando las demas al total. Mientras las celdas
 * suprimidas juntas no sumen {@code umbral} empresas distintas, se suprime
 * tambien la celda publicada con menos empresas.</li>
 * <li>El total se publica solo si alcanza el umbral; si no, se suprime todo.</li>
 * </ul>
 *
 * @param <K> valor de la dimension
 */
final class TablaAgregada<K> {

    private final Map<K, Acumulado> celdas = new LinkedHashMap<>();
    private final Function<K, String> nombre;
    private final boolean conValor;

    /**
     * @param claves todos los valores de la dimension, en el orden en que se
     *        publican (los que no reciben datos salen en cero)
     * @param nombre como se publica cada valor
     * @param conValor si la tabla publica una magnitud sumada; si no, el valor
     *        de las celdas va en null
     */
    TablaAgregada(
        Iterable<K> claves,
        Function<K, String> nombre,
        boolean conValor
    ) {
        this.nombre = nombre;
        this.conValor = conValor;
        for (K clave : claves) {
            celdas.put(clave, new Acumulado());
        }
    }

    /**
     * Suma el aporte de una empresa a la celda. Una clave que no estaba en la
     * dimension se ignora.
     *
     * @param valor puede ser null (no suma)
     */
    void sumar(K clave, UUID empresaId, long cantidad, BigDecimal valor) {
        Acumulado celda = celdas.get(clave);
        if (celda != null) {
            celda.sumar(empresaId, cantidad, valor);
        }
    }

    TablaEstadisticaDto publicar(int umbral) {
        Acumulado total = new Acumulado();
        celdas.values().forEach(total::agregar);
        Set<K> suprimidas = suprimidas(umbral, total);

        List<CeldaEstadisticaDto> filas = new ArrayList<>();
        celdas.forEach((clave, celda) ->
            filas.add(
                suprimidas.contains(clave)
                    ? suprimida(nombre.apply(clave))
                    : publicada(nombre.apply(clave), celda)
            )
        );
        return new TablaEstadisticaDto(
            filas,
            total.empresas.size() < umbral
                ? suprimida(null)
                : publicada(null, total)
        );
    }

    private Set<K> suprimidas(int umbral, Acumulado total) {
        Set<K> suprimidas = new HashSet<>();
        if (total.empresas.size() < umbral) {
            // Ninguna celda puede alcanzar el umbral: solo se publican los ceros
            celdas.forEach((clave, celda) -> {
                if (!celda.vacia()) {
                    suprimidas.add(clave);
                }
            });
            return suprimidas;
        }

        celdas.forEach((clave, celda) -> {
            if (!celda.vacia() && celda.empresas.size() < umbral) {
                suprimidas.add(clave);
            }
        });
        // Secundaria: las suprimidas juntas tienen que cubrir el umbral para
        // que restarlas del total no identifique a ninguna empresa
        while (
            !suprimidas.isEmpty() && empresasDe(suprimidas).size() < umbral
        ) {
            K siguiente = celdas
                .entrySet()
                .stream()
                .filter(e -> !suprimidas.contains(e.getKey()))
                .filter(e -> !e.getValue().vacia())
                .min(
                    Comparator.comparingInt((Map.Entry<K, Acumulado> e) ->
                        e.getValue().empresas.size()
                    ).thenComparingLong(e -> e.getValue().cantidad)
                )
                .map(Map.Entry::getKey)
                .orElse(null);
            if (siguiente == null) {
                break;
            }
            suprimidas.add(siguiente);
        }
        return suprimidas;
    }

    private Set<UUID> empresasDe(Set<K> claves) {
        Set<UUID> empresas = new HashSet<>();
        for (K clave : claves) {
            empresas.addAll(celdas.get(clave).empresas);
        }
        return empresas;
    }

    private CeldaEstadisticaDto publicada(String clave, Acumulado celda) {
        return new CeldaEstadisticaDto(
            clave,
            false,
            (long) celda.empresas.size(),
            celda.cantidad,
            conValor ? celda.valor : null
        );
    }

    private static CeldaEstadisticaDto suprimida(String clave) {
        return new CeldaEstadisticaDto(clave, true, null, null, null);
    }

    private static final class Acumulado {

        private final Set<UUID> empresas = new HashSet<>();
        private long cantidad;
        private BigDecimal valor = BigDecimal.ZERO;

        void sumar(UUID empresaId, long cantidad, BigDecimal valor) {
            empresas.add(empresaId);
            this.cantidad += cantidad;
            if (valor != null) {
                this.valor = this.valor.add(valor);
            }
        }

        void agregar(Acumulado otro) {
            empresas.addAll(otro.empresas);
            cantidad += otro.cantidad;
            valor = valor.add(otro.valor);
        }

        boolean vacia() {
            return empresas.isEmpty();
        }
    }
}
