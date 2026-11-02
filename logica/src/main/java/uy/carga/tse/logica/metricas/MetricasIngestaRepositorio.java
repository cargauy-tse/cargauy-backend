package uy.carga.tse.logica.metricas;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Sorts;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;

/**
 * Lee las fotos de metricas que publica cada instancia de ingesta-tracking
 * (PublicadorMetricas) en la coleccion {@value #COLECCION}: un documento por
 * instancia, que se pisa cada 15 segundos.
 */
@ApplicationScoped
public class MetricasIngestaRepositorio {

    static final String COLECCION = "metricas_ingesta";

    // Si Mongo no responde, que el endpoint conteste rapido igual (sin esto
    // el driver espera 30 segundos a encontrar un servidor)
    static final Duration ESPERA = Duration.ofSeconds(3);

    @Inject
    MongoDatabase baseTracking;

    /** Una foto por instancia, ordenadas por nombre. */
    public List<FotoIngesta> todas() {
        MongoCollection<Document> coleccion = baseTracking
            .withTimeout(ESPERA.toMillis(), TimeUnit.MILLISECONDS)
            .getCollection(COLECCION);
        List<FotoIngesta> fotos = new ArrayList<>();
        for (Document documento : coleccion
            .find()
            .sort(Sorts.ascending("_id"))) {
            fotos.add(aFoto(documento));
        }
        return fotos;
    }

    static FotoIngesta aFoto(Document documento) {
        Map<String, MedicionDto> mediciones = new TreeMap<>();
        Document porComponente = documento.get("mediciones", Document.class);
        if (porComponente != null) {
            porComponente.forEach((componente, valor) -> {
                if (valor instanceof Map<?, ?> mapa) {
                    mediciones.put(componente, Medicion.desdeMapa(texto(mapa)));
                }
            });
        }
        return new FotoIngesta(
            String.valueOf(documento.get("_id")),
            instante(documento.getDate("inicio")),
            instante(documento.getDate("tomadaEn")),
            mediciones
        );
    }

    private static Map<String, Object> texto(Map<?, ?> mapa) {
        Map<String, Object> claves = new TreeMap<>();
        mapa.forEach((clave, valor) ->
            claves.put(String.valueOf(clave), valor)
        );
        return claves;
    }

    private static Instant instante(Date fecha) {
        return fecha == null ? null : fecha.toInstant();
    }

    /** Lo que publico una instancia de ingesta. */
    public record FotoIngesta(
        String instancia,
        Instant inicio,
        Instant tomadaEn,
        Map<String, MedicionDto> mediciones
    ) {}
}
