package uy.carga.tse.logica.viaje;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import uy.carga.tse.datatypes.guia.PosicionRecorridoDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.logica.comun.Polilineas;
import uy.carga.tse.logica.tracking.PosicionAuditada;
import uy.carga.tse.logica.tracking.PosicionTracking;

/** Armado del recorrido real de una guia a partir de sus posiciones. */
public final class Recorridos {

    private Recorridos() {}

    /**
     * @param posiciones en orden, al menos una
     * @param toleranciaMetros distancia a la ruta esperada a partir de la cual
     *     una posicion queda fuera de ruta
     */
    public static RecorridoGuiaDto aDto(
        List<PosicionAuditada> posiciones,
        BigDecimal toleranciaMetros,
        boolean enCurso
    ) {
        double tolerancia = toleranciaMetros.doubleValue();
        double metros = 0;
        for (int i = 1; i < posiciones.size(); i++) {
            metros += Polilineas.distanciaMetros(
                coordenada(posiciones.get(i - 1).posicion()),
                coordenada(posiciones.get(i).posicion())
            );
        }
        return new RecorridoGuiaDto(
            BigDecimal.valueOf(metros / 1000).setScale(3, RoundingMode.HALF_UP),
            posiciones.getFirst().posicion().timestamp(),
            posiciones.getLast().posicion().timestamp(),
            enCurso,
            posiciones
                .stream()
                .map(p ->
                    new PosicionRecorridoDto(
                        p.posicion().timestamp(),
                        p.posicion().latitud(),
                        p.posicion().longitud(),
                        p.distanciaMetros() != null &&
                            p.distanciaMetros() > tolerancia
                    )
                )
                .toList()
        );
    }

    private static Coordinate coordenada(PosicionTracking posicion) {
        return new Coordinate(posicion.longitud(), posicion.latitud());
    }
}
