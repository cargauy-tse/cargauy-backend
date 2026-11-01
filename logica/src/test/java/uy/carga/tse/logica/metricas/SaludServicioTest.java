package uy.carga.tse.logica.metricas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mongodb.MongoTimeoutException;
import com.mongodb.client.MongoDatabase;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.apache.kafka.common.KafkaFuture;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.metricas.SaludDto;

class SaludServicioTest {

    private final SaludServicio servicio = new SaludServicio();
    private final Connection conexion = mock(Connection.class);
    private final Admin kafka = mock(Admin.class, RETURNS_DEEP_STUBS);

    @BeforeEach
    void preparar() throws Exception {
        servicio.baseDatos = mock(DataSource.class);
        when(servicio.baseDatos.getConnection()).thenReturn(conexion);
        when(conexion.isValid(anyInt())).thenReturn(true);
        servicio.baseTracking = mock(MongoDatabase.class);
        when(
            servicio.baseTracking.withTimeout(anyLong(), any(TimeUnit.class))
        ).thenReturn(servicio.baseTracking);
        when(
            kafka.describeCluster(any(DescribeClusterOptions.class)).clusterId()
        ).thenReturn(KafkaFuture.completedFuture("cluster"));
        servicio.crearAdmin = propiedades -> kafka;
    }

    private void conKafka() {
        servicio.iniciar(variable ->
            variable.equals("KAFKA_BOOTSTRAP_SERVERS") ? "kafka:9092" : null
        );
    }

    @Test
    void todoArribaDaUp() {
        conKafka();

        SaludDto salud = servicio.verificar();

        assertTrue(salud.arriba());
        assertEquals(
            Map.of("postgres", "UP", "mongo", "UP", "kafka", "UP"),
            salud.chequeos()
        );
    }

    @Test
    void sinKafkaConfiguradoNoCuentaComoCaido() {
        servicio.iniciar(variable -> null);

        SaludDto salud = servicio.verificar();

        assertNull(servicio.kafka);
        assertTrue(salud.arriba());
        assertEquals(SaludDto.NO_CONFIGURADO, salud.chequeos().get("kafka"));
    }

    @Test
    void postgresCaidoDaDown() throws Exception {
        conKafka();
        when(servicio.baseDatos.getConnection()).thenThrow(
            new SQLException("sin conexion")
        );

        SaludDto salud = servicio.verificar();

        assertFalse(salud.arriba());
        assertEquals(SaludDto.DOWN, salud.chequeos().get("postgres"));
        assertEquals(SaludDto.UP, salud.chequeos().get("mongo"));
    }

    @Test
    void unaConexionInvalidaDaDown() throws Exception {
        servicio.iniciar(variable -> null);
        when(conexion.isValid(anyInt())).thenReturn(false);

        assertEquals(
            SaludDto.DOWN,
            servicio.verificar().chequeos().get("postgres")
        );
    }

    @Test
    void mongoCaidoDaDown() {
        servicio.iniciar(variable -> null);
        when(servicio.baseTracking.runCommand(any(Bson.class))).thenThrow(
            new MongoTimeoutException("sin servidor")
        );

        SaludDto salud = servicio.verificar();

        assertFalse(salud.arriba());
        assertEquals(SaludDto.DOWN, salud.chequeos().get("mongo"));
    }

    @Test
    void kafkaCaidoDaDown() {
        conKafka();
        KafkaFuture<String> fallido = KafkaFuture.completedFuture(
            null
        ).thenApply(x -> {
            throw new IllegalStateException("broker caido");
        });
        when(
            kafka.describeCluster(any(DescribeClusterOptions.class)).clusterId()
        ).thenReturn(fallido);

        SaludDto salud = servicio.verificar();

        assertFalse(salud.arriba());
        assertEquals(SaludDto.DOWN, salud.chequeos().get("kafka"));
    }

    @Test
    void elClienteDeKafkaTieneTimeoutsCortos() {
        Properties propiedades = SaludServicio.propiedadesAdmin("kafka:9092");

        assertEquals(
            (int) SaludServicio.ESPERA.toMillis(),
            propiedades.get("request.timeout.ms")
        );
        assertEquals(
            (int) SaludServicio.ESPERA.toMillis(),
            propiedades.get("default.api.timeout.ms")
        );
    }
}
