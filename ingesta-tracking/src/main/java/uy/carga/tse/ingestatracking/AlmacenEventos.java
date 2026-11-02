package uy.carga.tse.ingestatracking;

import com.mongodb.MongoBulkWriteException;
import com.mongodb.bulk.BulkWriteError;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.InsertManyOptions;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Guarda los eventos de tracking en la coleccion */
class AlmacenEventos {

    static final int CLAVE_DUPLICADA = 11000;
    static final int DOCUMENTO_INVALIDO = 121;

    private static final Logger log = LoggerFactory.getLogger(
        AlmacenEventos.class
    );

    private final MongoCollection<Document> coleccion;

    AlmacenEventos(MongoCollection<Document> coleccion) {
        this.coleccion = coleccion;
    }

    /**
     * Crea (si no existe) el indice que usa el nucleo para la ultima
     * actividad de cada nodo de tracking. Va aca y no solo en el init de
     * Mongo porque ese script corre una unica vez, con el volumen vacio: asi
     * tambien llega a las bases que ya existen. Es idempotente.
     */
    void crearIndices() {
        coleccion.createIndex(
            Indexes.compoundIndex(
                Indexes.ascending("proveedor"),
                Indexes.descending("recibidoEn")
            ),
            new IndexOptions().name("proveedor_recibidoEn")
        );
    }

    /**
     * Inserta los eventos en un solo pedido. Los que ya estaban (reentregas de
     * Kafka) se ignoran, igual que los que rechaza el validator de la
     * coleccion: reintentarlos no los arregla y trancarian la particion.
     *
     * @return cuantos eventos nuevos se insertaron
     * @throws RuntimeException si falla por otro motivo (ej. Mongo caido); en
     *     ese caso el lote se puede reintentar entero
     */
    int guardar(List<EventoTracking> eventos) {
        if (eventos.isEmpty()) {
            return 0;
        }
        List<Document> documentos = new ArrayList<>();
        for (EventoTracking evento : eventos) {
            documentos.add(documento(evento));
        }
        try {
            // Sin orden: un duplicado no corta la insercion de los demas
            return coleccion
                .insertMany(documentos, new InsertManyOptions().ordered(false))
                .getInsertedIds()
                .size();
        } catch (MongoBulkWriteException e) {
            if (e.getWriteConcernError() != null) {
                throw e;
            }
            for (BulkWriteError error : e.getWriteErrors()) {
                if (error.getCode() == DOCUMENTO_INVALIDO) {
                    log.warn(
                        "Mongo rechazo el evento {}: {}",
                        documentos.get(error.getIndex()).get("_id"),
                        error.getMessage()
                    );
                } else if (error.getCode() != CLAVE_DUPLICADA) {
                    throw e;
                }
            }
            return e.getWriteResult().getInsertedCount();
        }
    }

    static Document documento(EventoTracking evento) {
        // GeoJSON: coordinates es [longitud, latitud]
        Document geom = new Document("type", "Point").append(
            "coordinates",
            List.of(evento.longitud(), evento.latitud())
        );
        Document documento = new Document("_id", evento.id())
            .append("matricula", evento.matricula())
            .append("timestamp", Date.from(evento.timestamp()))
            .append("geom", geom)
            .append("recibidoEn", new Date());
        if (evento.proveedor() != null) {
            documento.append("proveedor", evento.proveedor());
        }
        return documento;
    }
}
