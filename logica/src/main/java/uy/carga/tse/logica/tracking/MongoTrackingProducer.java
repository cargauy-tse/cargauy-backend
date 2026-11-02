package uy.carga.tse.logica.tracking;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Disposes;
import jakarta.enterprise.inject.Produces;
import org.bson.Document;

/**
 * Cliente de solo lectura a Mongo para que la logica pueda leer
 * eventos_tracking (usuario logica_ro: solo tiene permiso de lectura). Lee
 * MONGO_URI del entorno, mismo criterio que ConsumidorTracking en
 * ingesta-tracking.
 */
// beans.xml esta en modo "annotated": sin esta anotacion CDI no descubre el @Produces
@ApplicationScoped
public class MongoTrackingProducer {

    static final String COLECCION = "eventos_tracking";

    @Produces
    @ApplicationScoped
    MongoClient mongoClient() {
        return MongoClients.create(conexion());
    }

    void cerrar(@Disposes MongoClient cliente) {
        cliente.close();
    }

    // Resuelve la base de forma independiente del producer de MongoClient
    // (sin campo compartido entre los dos @Produces): con ambos como efectos
    // de CDI, un campo seteado en uno y leido en el otro corre el riesgo de
    // una carrera si los dos se piden casi al mismo tiempo (ej. al redeployar
    // en caliente con el timer de AuditoriaTrackingJob ya activo)
    @Produces
    @ApplicationScoped
    MongoCollection<Document> coleccionEventosTracking(MongoClient cliente) {
        return cliente
            .getDatabase(conexion().getDatabase())
            .getCollection(COLECCION);
    }

    /** La base de MONGO_URI, para las demas colecciones (ej. metricas). */
    @Produces
    @ApplicationScoped
    MongoDatabase baseTracking(MongoClient cliente) {
        return cliente.getDatabase(conexion().getDatabase());
    }

    private static ConnectionString conexion() {
        ConnectionString conexion = new ConnectionString(
            requerida("MONGO_URI")
        );
        if (conexion.getDatabase() == null) {
            throw new IllegalStateException(
                "MONGO_URI no indica la base de datos"
            );
        }
        return conexion;
    }

    private static String requerida(String variable) {
        String valor = System.getenv(variable);
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException(variable + " no esta definida");
        }
        return valor;
    }
}
