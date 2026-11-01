package uy.carga.tse.logica.metricas;

import com.mongodb.client.MongoDatabase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import javax.sql.DataSource;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.metricas.SaludDto;
import uy.carga.tse.logica.mensajeria.KafkaConfig;

/**
 * Health check de readiness de la logica. Cada dependencia tiene
 * {@link #ESPERA} para contestar, asi el chequeo entero tarda a lo sumo unos
 * segundos aunque esten todas caidas. Kafka sin configurar (ver
 * {@link KafkaConfig}) no cuenta como caido: la logica funciona sin el.
 * <p>
 * Singleton sin locks: los chequeos no tienen estado salvo el cliente
 * administrativo de Kafka, que es thread-safe y se crea una sola vez.
 */
@Singleton
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class SaludServicio implements SaludServicioLocal {

    static final Duration ESPERA = Duration.ofSeconds(2);

    private static final Logger log = LoggerFactory.getLogger(
        SaludServicio.class
    );

    @Resource(lookup = "java:jboss/datasources/CargaUyDS")
    DataSource baseDatos;

    @Inject
    MongoDatabase baseTracking;

    Function<Properties, Admin> crearAdmin = Admin::create;

    Admin kafka;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        KafkaConfig config = KafkaConfig.fromLookup(entorno);
        if (config.configurado()) {
            kafka = crearAdmin.apply(propiedadesAdmin(config.servidores()));
        }
    }

    static Properties propiedadesAdmin(String servidores) {
        int espera = (int) ESPERA.toMillis();
        Properties propiedades = new Properties();
        propiedades.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, servidores);
        propiedades.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, espera);
        propiedades.put(
            AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG,
            espera
        );
        return propiedades;
    }

    @PreDestroy
    void detener() {
        if (kafka != null) {
            kafka.close(ESPERA);
        }
    }

    @Override
    public SaludDto verificar() {
        Map<String, String> chequeos = new LinkedHashMap<>();
        chequeos.put("postgres", estado("postgres", this::postgres));
        chequeos.put("mongo", estado("mongo", this::mongo));
        chequeos.put(
            "kafka",
            kafka == null
                ? SaludDto.NO_CONFIGURADO
                : estado("kafka", this::kafka)
        );
        boolean caido = chequeos.containsValue(SaludDto.DOWN);
        return new SaludDto(caido ? SaludDto.DOWN : SaludDto.UP, chequeos);
    }

    private void postgres() throws Exception {
        try (Connection conexion = baseDatos.getConnection()) {
            if (!conexion.isValid((int) ESPERA.toSeconds())) {
                throw new IllegalStateException("la conexion no es valida");
            }
        }
    }

    private void mongo() {
        baseTracking
            .withTimeout(ESPERA.toMillis(), TimeUnit.MILLISECONDS)
            .runCommand(new Document("ping", 1));
    }

    private void kafka() throws Exception {
        kafka
            .describeCluster(
                new DescribeClusterOptions().timeoutMs((int) ESPERA.toMillis())
            )
            .clusterId()
            .get(ESPERA.toMillis() * 2, TimeUnit.MILLISECONDS);
    }

    private static String estado(String nombre, Chequeo chequeo) {
        try {
            chequeo.ejecutar();
            return SaludDto.UP;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SaludDto.DOWN;
        } catch (Exception e) {
            log.warn("Health check: {} no responde: {}", nombre, e.toString());
            return SaludDto.DOWN;
        }
    }

    @FunctionalInterface
    private interface Chequeo {
        void ejecutar() throws Exception;
    }
}
