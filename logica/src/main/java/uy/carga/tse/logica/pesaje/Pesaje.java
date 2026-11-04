package uy.carga.tse.logica.pesaje;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pesaje registrado por una balanza de peaje, tal como lo devuelve un nodo
 * del Sistema de Balanzas. No se guarda en la base de carga.uy (ver 7.7 del
 * documento de arquitectura).
 *
 * @param matricula matricula del vehiculo pesado, como la informa la balanza
 * @param timestamp instante del pesaje
 * @param peso      peso total registrado (vehiculo mas carga), en kg
 * @param balanza   nombre del nodo de balanzas que lo informo (como esta
 *                  registrado en el backoffice)
 */
public record Pesaje(
    String matricula,
    Instant timestamp,
    BigDecimal peso,
    String balanza
) {
    /**
     * Junta pesajes de varios nodos: los ordena por instante (y por balanza
     * ante empates, para que el orden sea estable) y saca los repetidos
     * (misma matricula, instante y peso informados por dos nodos).
     */
    public static List<Pesaje> juntar(List<Pesaje> pesajes) {
        Set<String> vistos = new HashSet<>();
        return pesajes
            .stream()
            .sorted(
                Comparator.comparing(Pesaje::timestamp).thenComparing(
                    Pesaje::balanza
                )
            )
            .filter(p ->
                vistos.add(
                    p.matricula() +
                        "|" +
                        p.timestamp() +
                        "|" +
                        p.peso().stripTrailingZeros().toPlainString()
                )
            )
            .toList();
    }
}
