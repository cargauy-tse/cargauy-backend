package uy.carga.tse.logica.comun;

import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

/**
 * Conversion entre el formato Encoded Polyline de Google (precision 5) y
 * {@link LineString} de JTS (SRID 4326, x = longitud, y = latitud).
 *
 * @see <a href="https://developers.google.com/maps/documentation/utilities/polylinealgorithm">Encoded Polyline Algorithm</a>
 */
public final class Polilineas {

    private static final double FACTOR = 1e5;

    private static final double RADIO_TIERRA_METROS = 6_371_008.8;

    private static final GeometryFactory FABRICA = new GeometryFactory(
        new PrecisionModel(),
        Coordenadas.SRID_WGS84
    );

    private Polilineas() {}

    /**
     * @throws IllegalArgumentException si el texto no es una polilinea valida
     *     o tiene menos de dos puntos
     */
    public static LineString decodificar(String polilinea) {
        int largo = polilinea.length();
        List<Coordinate> puntos = new ArrayList<>();
        int i = 0;
        long lat = 0;
        long lng = 0;
        while (i < largo) {
            long[] dLat = siguiente(polilinea, i);
            i = (int) dLat[1];
            if (i >= largo) {
                throw new IllegalArgumentException(
                    "Polilinea truncada: falta la longitud"
                );
            }
            long[] dLng = siguiente(polilinea, i);
            i = (int) dLng[1];
            lat += dLat[0];
            lng += dLng[0];
            puntos.add(new Coordinate(lng / FACTOR, lat / FACTOR));
        }
        if (puntos.size() < 2) {
            throw new IllegalArgumentException(
                "La polilinea tiene que tener al menos dos puntos"
            );
        }
        return FABRICA.createLineString(puntos.toArray(Coordinate[]::new));
    }

    public static String codificar(LineString trazado) {
        StringBuilder texto = new StringBuilder();
        long latAnterior = 0;
        long lngAnterior = 0;
        for (Coordinate c : trazado.getCoordinates()) {
            long lat = Math.round(c.getY() * FACTOR);
            long lng = Math.round(c.getX() * FACTOR);
            agregar(texto, lat - latAnterior);
            agregar(texto, lng - lngAnterior);
            latAnterior = lat;
            lngAnterior = lng;
        }
        return texto.toString();
    }

    /** Distancia sobre la esfera (haversine), en metros. */
    public static double distanciaMetros(Coordinate a, Coordinate b) {
        double lat1 = Math.toRadians(a.getY());
        double lat2 = Math.toRadians(b.getY());
        double dLat = lat2 - lat1;
        double dLng = Math.toRadians(b.getX() - a.getX());
        double h =
            Math.pow(Math.sin(dLat / 2), 2) +
            Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(dLng / 2), 2);
        return 2 * RADIO_TIERRA_METROS * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    public static double distanciaMetros(Coordinate a, Point b) {
        return distanciaMetros(a, b.getCoordinate());
    }

    /**
     * Distancia minima del punto al trazado, en metros. Proyecta cada tramo
     * en un plano tangente centrado en el punto (equirectangular), asi que es
     * exacta a escala de un desvio de ruta (hasta decenas de km) y se
     * subestima un poco a distancias mayores, que igual superan cualquier
     * tolerancia razonable.
     */
    public static double distanciaMetros(Coordinate punto, LineString trazado) {
        double escalaX =
            Math.cos(Math.toRadians(punto.getY())) * RADIO_TIERRA_METROS;
        Coordinate[] vertices = trazado.getCoordinates();
        double minima = Double.POSITIVE_INFINITY;
        for (int i = 1; i < vertices.length; i++) {
            double ax =
                Math.toRadians(vertices[i - 1].getX() - punto.getX()) * escalaX;
            double ay =
                Math.toRadians(vertices[i - 1].getY() - punto.getY()) *
                RADIO_TIERRA_METROS;
            double bx =
                Math.toRadians(vertices[i].getX() - punto.getX()) * escalaX;
            double by =
                Math.toRadians(vertices[i].getY() - punto.getY()) *
                RADIO_TIERRA_METROS;
            minima = Math.min(minima, distanciaAlOrigen(ax, ay, bx, by));
        }
        return minima;
    }

    /** Distancia del origen al segmento AB, en el plano. */
    private static double distanciaAlOrigen(
        double ax,
        double ay,
        double bx,
        double by
    ) {
        double dx = bx - ax;
        double dy = by - ay;
        double largo2 = dx * dx + dy * dy;
        double t =
            largo2 == 0
                ? 0
                : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / largo2));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    /** Valor del siguiente numero y la posicion donde termina. */
    private static long[] siguiente(String polilinea, int desde) {
        long resultado = 0;
        int corrimiento = 0;
        int i = desde;
        int b;
        do {
            if (i >= polilinea.length() || corrimiento > 30) {
                throw new IllegalArgumentException("Polilinea mal formada");
            }
            b = polilinea.charAt(i++) - 63;
            if (b < 0 || b > 63) {
                throw new IllegalArgumentException(
                    "Caracter invalido en la polilinea"
                );
            }
            resultado |= (long) (b & 0x1f) << corrimiento;
            corrimiento += 5;
        } while (b >= 0x20);
        long valor = (resultado & 1) != 0 ? ~(resultado >> 1) : resultado >> 1;
        return new long[] { valor, i };
    }

    private static void agregar(StringBuilder texto, long valor) {
        long v = valor < 0 ? ~(valor << 1) : valor << 1;
        while (v >= 0x20) {
            texto.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        texto.append((char) (v + 63));
    }
}
