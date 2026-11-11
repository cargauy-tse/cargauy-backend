package uy.carga.tse.logica.guia;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Intervalo real de un viaje (EventoInicio a EventoFin), armado directamente
 * por la consulta {@link GuiaRepositorio#viajesDelDia}. {@code fin} es null
 * si el viaje sigue en curso sin EventoFin.
 */
public record ViajeDelVehiculo(UUID guiaId, Instant inicio, Instant fin) {
    /**
     * Si el instante cae dentro del viaje, incluidos los extremos. Un viaje
     * sin fin se acota con el periodo maximo de viaje; sin configuracion
     * (null) no se acota.
     */
    public boolean contiene(Instant instante, Duration periodoMaximoViaje) {
        if (instante.isBefore(inicio)) {
            return false;
        }
        if (fin != null) {
            return !instante.isAfter(fin);
        }
        return (
            periodoMaximoViaje == null ||
            !instante.isAfter(inicio.plus(periodoMaximoViaje))
        );
    }
}
