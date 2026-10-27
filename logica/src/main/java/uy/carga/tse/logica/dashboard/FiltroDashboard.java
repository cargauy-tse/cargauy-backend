package uy.carga.tse.logica.dashboard;

import java.time.LocalDate;
import java.util.Set;
import uy.carga.tse.entidades.enums.TipoCarga;

/**
 * Filtros del dashboard ya validados.
 *
 * @param tiposCarga vacio: todos
 * @param zonaOrigen null: sin filtro por zona de origen
 * @param zonaDestino null: sin filtro por zona de destino
 */
public record FiltroDashboard(
    LocalDate desde,
    LocalDate hasta,
    Set<TipoCarga> tiposCarga,
    Zona zonaOrigen,
    Zona zonaDestino
) {
    /** Si las infracciones se tienen que filtrar a traves de su guia. */
    public boolean filtraPorGuia() {
        return (
            !tiposCarga.isEmpty() || zonaOrigen != null || zonaDestino != null
        );
    }

    /** Circulo alrededor de un punto (WGS84). */
    public record Zona(double latitud, double longitud, double radioKm) {
        public double radioMetros() {
            return radioKm * 1000;
        }
    }
}
