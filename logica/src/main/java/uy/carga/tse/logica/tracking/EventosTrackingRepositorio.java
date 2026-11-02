package uy.carga.tse.logica.tracking;

import com.mongodb.client.AggregateIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.bson.Document;

/**
 * Lectura de eventos_tracking (coleccion de Mongo escrita por
 * ingesta-tracking). {@link #porMatricula} no trae cada evento individual a
 * la JVM: con ~100-300 eventos/s eso serian millones de documentos por
 * ventana, todos repitiendo la misma matricula cada 30s. En cambio, Mongo
 * devuelve directamente las matriculas distintas con sus fechas distintas y
 * cantidad de eventos, agregadas del lado del servidor. {@link #posiciones}
 * si trae los eventos, pero de un solo vehiculo y viaje (o dia).
 */
@ApplicationScoped
public class EventosTrackingRepositorio {

    static final String ZONA = "America/Montevideo";

    @Inject
    MongoCollection<Document> coleccionEventosTracking;

    /**
     * Matriculas con actividad entre {@code desde} (inclusive) y
     * {@code hastaExclusive}, segun el momento en que el evento se guardo en
     * Mongo (campo {@code recibidoEn}), no el timestamp propio del evento:
     * asi no se pierden eventos que llegan tarde por perdida de
     * conectividad del vehiculo.
     */
    public List<MatriculaConActividad> porMatricula(
        Instant desde,
        Instant hastaExclusive
    ) {
        AggregateIterable<Document> resultado =
            coleccionEventosTracking.aggregate(
                List.of(
                    Aggregates.match(
                        Filters.and(
                            Filters.gte("recibidoEn", Date.from(desde)),
                            Filters.lt("recibidoEn", Date.from(hastaExclusive))
                        )
                    ),
                    Aggregates.group(
                        "$matricula",
                        Accumulators.addToSet(
                            "fechas",
                            new Document(
                                "$dateTrunc",
                                new Document("date", "$timestamp")
                                    .append("unit", "day")
                                    .append("timezone", ZONA)
                            )
                        ),
                        Accumulators.sum("cantidadEventos", 1)
                    )
                )
            );

        List<MatriculaConActividad> actividad = new ArrayList<>();
        for (Document documento : resultado) {
            actividad.add(aActividad(documento));
        }
        return actividad;
    }

    /**
     * Posiciones del vehiculo entre {@code desde} y {@code hasta} (inclusive)
     * segun el timestamp propio del evento, en orden cronologico. A
     * diferencia de {@link #porMatricula}, trae cada evento: esta acotado a
     * un vehiculo y un viaje (o un dia) y usa el
     * indice (matricula, timestamp).
     */
    public List<PosicionTracking> posiciones(
        String matricula,
        Instant desde,
        Instant hasta
    ) {
        List<PosicionTracking> posiciones = new ArrayList<>();
        for (Document documento : coleccionEventosTracking
            .find(
                Filters.and(
                    Filters.eq("matricula", matricula),
                    Filters.gte("timestamp", Date.from(desde)),
                    Filters.lte("timestamp", Date.from(hasta))
                )
            )
            .projection(
                Projections.fields(
                    Projections.include("timestamp", "geom"),
                    Projections.excludeId()
                )
            )
            .sort(Sorts.ascending("timestamp"))) {
            List<Double> coordenadas = documento
                .get("geom", Document.class)
                .getList("coordinates", Double.class);
            posiciones.add(
                new PosicionTracking(
                    documento.getDate("timestamp").toInstant(),
                    coordenadas.get(0),
                    coordenadas.get(1)
                )
            );
        }
        return posiciones;
    }

    /**
     * Ultimo evento guardado con ese proveedor y cuantos se guardaron desde
     * {@code desde}, segun {@code recibidoEn}. Las dos consultas usan el
     * indice (proveedor, recibidoEn), que crea ingesta-tracking al arrancar.
     */
    public ActividadProveedor actividad(String proveedor, Instant desde) {
        Document ultimo = coleccionEventosTracking
            .find(Filters.eq("proveedor", proveedor))
            .projection(
                Projections.fields(
                    Projections.include("recibidoEn"),
                    Projections.excludeId()
                )
            )
            .sort(Sorts.descending("recibidoEn"))
            .first();
        long cantidad = coleccionEventosTracking.countDocuments(
            Filters.and(
                Filters.eq("proveedor", proveedor),
                Filters.gte("recibidoEn", Date.from(desde))
            )
        );
        return new ActividadProveedor(
            ultimo == null ? null : ultimo.getDate("recibidoEn").toInstant(),
            cantidad
        );
    }

    private static MatriculaConActividad aActividad(Document documento) {
        String matricula = documento.getString("_id");
        List<Date> fechas = documento.getList("fechas", Date.class);
        ZoneId zona = ZoneId.of(ZONA);
        Set<LocalDate> fechasLocales = fechas
            .stream()
            .map(fecha -> fecha.toInstant().atZone(zona).toLocalDate())
            .collect(Collectors.toSet());
        long cantidadEventos = (
            (Number) documento.get("cantidadEventos")
        ).longValue();
        return new MatriculaConActividad(
            matricula,
            fechasLocales,
            cantidadEventos
        );
    }
}
