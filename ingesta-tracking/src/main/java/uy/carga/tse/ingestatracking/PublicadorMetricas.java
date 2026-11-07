package uy.carga.tse.ingestatracking;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReplaceOptions;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.ejb.DependsOn;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;
import uy.carga.tse.datatypes.traza.InterceptorTraza;

/**
 * Publica cada {@link #INTERVALO} las metricas de esta instancia en la
 * coleccion {@value #COLECCION} de Mongo, un documento por instancia
 * ({@code _id} = nombre del host) que se pisa en cada corrida. La logica lo
 * lee para su endpoint de metricas: asi la ingesta no necesita exponer HTTP
 * ni la logica conectarse a ella, usan el Mongo que ya comparten.
 * <p>
 * Los contadores son acumulados desde que arranco la instancia
 * ({@code inicio}). Si la instancia se cae deja de actualizar
 * {@code tomadaEn}, y la logica la muestra como STALE. Un indice TTL sobre
 * {@code tomadaEn} borra a las {@link #RETENCION} el documento de una
 * instancia que ya no existe.
 */
@Singleton
@Interceptors(InterceptorTraza.class)
@Startup
@DependsOn("ConsumidorTracking")
public class PublicadorMetricas {

    static final String COLECCION = "metricas_ingesta";
    static final String COMPONENTE = "tracking";
    static final Duration INTERVALO = Duration.ofSeconds(15);
    static final Duration RETENCION = Duration.ofDays(1);

    private static final Logger log = LoggerFactory.getLogger(
        PublicadorMetricas.class
    );

    @Inject
    ConsumidorTracking consumidor;

    MongoCollection<Document> coleccion;
    String instancia;
    Clock reloj = Clock.systemUTC();

    Instant inicio;
    private MongoClient mongo;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        inicio = reloj.instant();
        instancia = nombreInstancia(entorno);
        String mongoUri = entorno.apply("MONGO_URI");
        if (mongoUri == null || mongoUri.isBlank()) {
            throw new IllegalStateException("MONGO_URI no esta definida");
        }
        ConnectionString conexion = new ConnectionString(mongoUri);
        if (conexion.getDatabase() == null) {
            throw new IllegalStateException(
                "MONGO_URI no indica la base de datos"
            );
        }
        mongo = MongoClients.create(conexion);
        coleccion = mongo
            .getDatabase(conexion.getDatabase())
            .getCollection(COLECCION);
        crearIndiceTtl();
        log.info(
            "Metricas de la ingesta en {} como instancia {}",
            COLECCION,
            instancia
        );
    }

    // Idempotente: si ya existe no hace nada. Va aca y no en
    // infra/mongodb/init porque esos scripts corren solo con el volumen vacio
    private void crearIndiceTtl() {
        try {
            coleccion.createIndex(
                Indexes.ascending("tomadaEn"),
                new IndexOptions().expireAfter(
                    RETENCION.toSeconds(),
                    TimeUnit.SECONDS
                )
            );
        } catch (RuntimeException e) {
            log.warn(
                "No se pudo crear el indice TTL de {}: {}",
                COLECCION,
                e.getMessage()
            );
        }
    }

    // No persistente: cada instancia publica lo suyo mientras esta arriba.
    // Nunca deja escapar una excepcion: si Mongo no responde, la proxima
    // corrida vuelve a intentar
    @Schedule(second = "*/15", minute = "*", hour = "*", persistent = false)
    void publicar() {
        try {
            coleccion.replaceOne(
                Filters.eq("_id", instancia),
                documento(
                    instancia,
                    inicio,
                    reloj.instant(),
                    Map.of(COMPONENTE, consumidor.foto())
                ),
                new ReplaceOptions().upsert(true)
            );
        } catch (RuntimeException e) {
            log.warn(
                "No se pudieron publicar las metricas de la ingesta: {}",
                e.getMessage()
            );
        }
    }

    static Document documento(
        String instancia,
        Instant inicio,
        Instant tomadaEn,
        Map<String, MedicionDto> mediciones
    ) {
        Document porComponente = new Document();
        mediciones.forEach((componente, foto) ->
            porComponente.append(componente, new Document(Medicion.aMapa(foto)))
        );
        return new Document("_id", instancia)
            .append("inicio", Date.from(inicio))
            .append("tomadaEn", Date.from(tomadaEn))
            .append("mediciones", porComponente);
    }

    /**
     * HOSTNAME (lo define Docker y la mayoria de las plataformas), si no el
     * nombre del nodo de WildFly o el del host.
     */
    static String nombreInstancia(Function<String, String> entorno) {
        String host = entorno.apply("HOSTNAME");
        if (host != null && !host.isBlank()) {
            return host.strip();
        }
        String nodo = System.getProperty("jboss.node.name");
        if (nodo != null && !nodo.isBlank()) {
            return nodo;
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            return "ingesta";
        }
    }

    @PreDestroy
    void detener() {
        if (mongo != null) {
            mongo.close();
        }
    }
}
