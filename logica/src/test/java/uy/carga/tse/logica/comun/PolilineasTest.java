package uy.carga.tse.logica.comun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;

class PolilineasTest {

    // Ejemplo de la documentacion de Google
    private static final String EJEMPLO = "_p~iF~ps|U_ulLnnqC_mqNvxq`@";

    @Test
    void decodificaElEjemploDeGoogleConXLongitudEYLatitud() {
        LineString trazado = Polilineas.decodificar(EJEMPLO);

        assertEquals(Coordenadas.SRID_WGS84, trazado.getSRID());
        assertEquals(3, trazado.getNumPoints());
        assertPunto(38.5, -120.2, trazado.getCoordinateN(0));
        assertPunto(40.7, -120.95, trazado.getCoordinateN(1));
        assertPunto(43.252, -126.453, trazado.getCoordinateN(2));
    }

    @Test
    void codificaElEjemploDeGoogle() {
        assertEquals(
            EJEMPLO,
            Polilineas.codificar(Polilineas.decodificar(EJEMPLO))
        );
    }

    @Test
    void rechazaPolilineasInvalidas() {
        assertThrows(IllegalArgumentException.class, () ->
            Polilineas.decodificar("")
        );
        // un solo punto
        assertThrows(IllegalArgumentException.class, () ->
            Polilineas.decodificar("_p~iF~ps|U")
        );
        // falta la longitud del ultimo punto
        assertThrows(IllegalArgumentException.class, () ->
            Polilineas.decodificar("_p~iF~ps|U_ulL")
        );
        assertThrows(IllegalArgumentException.class, () ->
            Polilineas.decodificar("_p~iF~ps|U _ulLnnqC")
        );
    }

    @Test
    void midenDistanciasEnMetros() {
        // Montevideo - Salto, ~420 km en linea recta
        double metros = Polilineas.distanciaMetros(
            new Coordinate(-56.1913, -34.9058),
            new Coordinate(-57.9667, -31.3833)
        );

        assertEquals(424_000, metros, 5_000);
    }

    private static void assertPunto(double lat, double lng, Coordinate c) {
        assertEquals(lat, c.getY(), 1e-9);
        assertEquals(lng, c.getX(), 1e-9);
    }
}
