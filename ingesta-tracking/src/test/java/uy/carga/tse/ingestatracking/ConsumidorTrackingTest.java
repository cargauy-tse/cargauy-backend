package uy.carga.tse.ingestatracking;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.MongoTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import javax.security.auth.login.AppConfigurationEntry;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.config.types.Password;
import org.apache.kafka.common.security.JaasContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.metricas.MedicionDto;

class ConsumidorTrackingTest {

    private static final String TOPIC = "tracking-eventos";
    private static final TopicPartition PARTICION = new TopicPartition(
        TOPIC,
        0
    );
    private static final String VALIDO = """
    {"matricula":"SBA1234","timestamp":"2026-10-14T15:30:00Z",\
    "geom":{"type":"Point","coordinates":[-56.1645,-34.9011]}}""";

    private static final Duration LIMITE = Duration.ofSeconds(5);

    private final ConsumidorTracking consumidor = new ConsumidorTracking();
    private final MockConsumer<String, String> kafka = new MockConsumer<>(
        "earliest"
    );

    @BeforeEach
    void preparar() {
        consumidor.consumidor = kafka;
        consumidor.almacen = mock(AlmacenEventos.class);
        consumidor.topic = TOPIC;
        consumidor.esperaReintento = Duration.ZERO;
        kafka.assign(List.of(PARTICION));
        kafka.updateBeginningOffsets(Map.of(PARTICION, 0L));
    }

    private void publicar(long offset, String value) {
        kafka.addRecord(
            new ConsumerRecord<>(TOPIC, 0, offset, "SBA1234", value)
        );
    }

    private OffsetAndMetadata confirmado() {
        return kafka.committed(Set.of(PARTICION)).get(PARTICION);
    }

    @Test
    void guardaElLoteYConfirmaElOffset() {
        publicar(0, VALIDO);
        publicar(1, VALIDO.replace("15:30:00", "15:30:30"));

        consumidor.procesarLote();

        verify(consumidor.almacen).guardar(
            List.of(
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:00Z"),
                    -56.1645,
                    -34.9011
                ),
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:30Z"),
                    -56.1645,
                    -34.9011
                )
            )
        );
        assertEquals(2, confirmado().offset());
    }

    @Test
    void descartaLosMensajesInvalidosYConfirmaIgual() {
        publicar(0, "no es json");
        publicar(1, VALIDO);

        consumidor.procesarLote();

        verify(consumidor.almacen).guardar(
            List.of(
                new EventoTracking(
                    "SBA1234",
                    Instant.parse("2026-10-14T15:30:00Z"),
                    -56.1645,
                    -34.9011
                )
            )
        );
        assertEquals(2, confirmado().offset());
    }

    @Test
    void siNoSePuedeGuardarNoConfirmaYVuelveAlPrincipioDelLote() {
        when(consumidor.almacen.guardar(anyList())).thenThrow(
            new MongoTimeoutException("sin servidor")
        );
        publicar(0, VALIDO);
        publicar(1, VALIDO);

        consumidor.procesarLote();

        assertNull(confirmado());
        assertEquals(0, kafka.position(PARTICION));
    }

    @Test
    void cuentaLosEventosGuardadosYLosDescartados() {
        when(consumidor.almacen.guardar(anyList())).thenReturn(1);
        publicar(0, "no es json");
        publicar(1, VALIDO);

        consumidor.procesarLote();

        MedicionDto foto = consumidor.foto();
        assertEquals(1, foto.procesados());
        assertEquals(1, foto.descartados());
        assertEquals(Map.of("EventoInvalidoException", 1L), foto.errores());
        assertEquals(1, foto.latenciaMs().muestras());
        assertEquals(1, foto.demoraMs().muestras());
    }

    @Test
    void cuentaElErrorSiNoSePuedeGuardar() {
        when(consumidor.almacen.guardar(anyList())).thenThrow(
            new MongoTimeoutException("sin servidor")
        );
        publicar(0, VALIDO);

        consumidor.procesarLote();

        MedicionDto foto = consumidor.foto();
        assertEquals(0, foto.procesados());
        assertEquals(Map.of("MongoTimeoutException", 1L), foto.errores());
    }

    @Test
    void elLagEsLoQueFaltaLeerEnLasParticionesAsignadas() {
        kafka.updateEndOffsets(Map.of(PARTICION, 5L));
        publicar(0, VALIDO);
        publicar(1, VALIDO);

        consumidor.procesarLote();

        assertEquals(3L, consumidor.foto().lag());
    }

    @Test
    void sinParticionesAsignadasElLagNoSeSabe() {
        kafka.assign(List.of());

        assertNull(consumidor.lag());
    }

    @Test
    void noHaceNadaSiNoLlegaronMensajes() {
        consumidor.procesarLote();

        assertNull(confirmado());
    }

    @Test
    void exigeLasVariablesDeConexion() {
        assertThrows(IllegalStateException.class, () ->
            consumidor.iniciar(variable -> null)
        );
        assertThrows(IllegalStateException.class, () ->
            consumidor.iniciar(variable ->
                variable.equals("MONGO_URI")
                    ? "mongodb://localhost:27017"
                    : "kafka:9092"
            )
        );
    }

    /** Un consumidor nuevo, sin la particion asignada, para correr el loop. */
    private ConsumidorTracking conLoop(MockConsumer<String, String> nuevo) {
        ConsumidorTracking loop = new ConsumidorTracking();
        loop.consumidor = nuevo;
        loop.almacen = consumidor.almacen;
        loop.topic = TOPIC;
        loop.esperaReintento = Duration.ZERO;
        return loop;
    }

    private static void asignarYPublicar(MockConsumer<String, String> nuevo) {
        nuevo.rebalance(List.of(PARTICION));
        nuevo.updateBeginningOffsets(Map.of(PARTICION, 0L));
        nuevo.addRecord(new ConsumerRecord<>(TOPIC, 0, 0, "SBA1234", VALIDO));
    }

    private static Map<String, String> entorno(String mongoUri) {
        Map<String, String> entorno = new HashMap<>();
        entorno.put("MONGO_URI", mongoUri);
        entorno.put("KAFKA_BOOTSTRAP_SERVERS", "kafka:9093");
        entorno.put("KAFKA_SASL_USER", "ingesta");
        entorno.put("KAFKA_SASL_PASSWORD", "secreta");
        entorno.put("KAFKA_SSL_CA_LOCATION", "/certs/ca.pem");
        return entorno;
    }

    @Test
    void consumirSeSuscribeGuardaYAlDetenerseCierraElConsumidor() {
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        ConsumidorTracking loop = conLoop(nuevo);
        nuevo.schedulePollTask(() -> asignarYPublicar(nuevo));
        nuevo.schedulePollTask(loop::detener);

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        assertEquals(Set.of(TOPIC), nuevo.subscription());
        verify(consumidor.almacen).guardar(anyList());
        assertTrue(nuevo.closed());
    }

    @Test
    void consumirSigueDespuesDeUnErrorDelPoll() {
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        ConsumidorTracking loop = conLoop(nuevo);
        nuevo.schedulePollTask(() ->
            nuevo.setPollException(new KafkaException("broker caido"))
        );
        nuevo.schedulePollTask(() -> asignarYPublicar(nuevo));
        nuevo.schedulePollTask(loop::detener);

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        verify(consumidor.almacen).guardar(anyList());
        assertTrue(nuevo.closed());
    }

    @Test
    void siLoInterrumpenEnLaEsperaDelReintentoTermina() {
        when(consumidor.almacen.guardar(anyList())).thenThrow(
            new MongoTimeoutException("sin servidor")
        );
        MockConsumer<String, String> nuevo = new MockConsumer<>("earliest");
        ConsumidorTracking loop = conLoop(nuevo);
        loop.esperaReintento = Duration.ofMinutes(1);
        nuevo.schedulePollTask(() -> {
            asignarYPublicar(nuevo);
            Thread.currentThread().interrupt();
        });

        assertTimeoutPreemptively(LIMITE, loop::consumir);

        assertTrue(nuevo.closed());
    }

    @Test
    void detenerSinHaberArrancadoNoFalla() {
        assertDoesNotThrow(new ConsumidorTracking()::detener);
    }

    @Test
    void topicPorDefectoYConfigurable() {
        // Sin base en la URI falla despues de leer el topic, antes de
        // conectarse
        Map<String, String> sinTopic = entorno("mongodb://localhost:27017");
        ConsumidorTracking porDefecto = new ConsumidorTracking();
        assertThrows(IllegalStateException.class, () ->
            porDefecto.iniciar(sinTopic::get)
        );
        assertEquals(ConsumidorTracking.TOPIC_POR_DEFECTO, porDefecto.topic);

        Map<String, String> enBlanco = entorno("mongodb://localhost:27017");
        enBlanco.put("KAFKA_TOPIC", "  ");
        ConsumidorTracking blanco = new ConsumidorTracking();
        assertThrows(IllegalStateException.class, () ->
            blanco.iniciar(enBlanco::get)
        );
        assertEquals(ConsumidorTracking.TOPIC_POR_DEFECTO, blanco.topic);

        Map<String, String> conTopic = entorno("mongodb://localhost:27017");
        conTopic.put("KAFKA_TOPIC", "otro-topic");
        ConsumidorTracking configurado = new ConsumidorTracking();
        assertThrows(IllegalStateException.class, () ->
            configurado.iniciar(conTopic::get)
        );
        assertEquals("otro-topic", configurado.topic);
    }

    @Test
    void exigeQueLaUriDeMongoIndiqueLaBase() {
        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () -> consumidor.iniciar(entorno("mongodb://localhost:27017")::get)
        );

        assertEquals("MONGO_URI no indica la base de datos", e.getMessage());
    }

    @Test
    void exigeCadaVariableRequerida() {
        for (String variable : entorno("x").keySet()) {
            Map<String, String> incompleto = entorno(
                "mongodb://localhost:27017/tracking"
            );
            incompleto.put(variable, " ");

            IllegalStateException e = assertThrows(
                IllegalStateException.class,
                () -> new ConsumidorTracking().iniciar(incompleto::get)
            );
            assertEquals(variable + " no esta definida", e.getMessage());
        }
    }

    @Test
    void propiedadesUsanTlsYScramConElCertificadoPem() {
        Properties propiedades = ConsumidorTracking.propiedades(
            "kafka:9093",
            "grupo",
            "ingesta",
            "secreta",
            "/certs/ca.pem"
        );

        assertEquals(
            "kafka:9093",
            propiedades.get(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG)
        );
        assertEquals("grupo", propiedades.get(ConsumerConfig.GROUP_ID_CONFIG));
        assertEquals(
            false,
            propiedades.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG)
        );
        assertEquals(
            "earliest",
            propiedades.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG)
        );
        assertEquals(
            "SASL_SSL",
            propiedades.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG)
        );
        assertEquals(
            "SCRAM-SHA-512",
            propiedades.get(SaslConfigs.SASL_MECHANISM)
        );
        assertEquals(
            "PEM",
            propiedades.get(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG)
        );
        assertEquals(
            "/certs/ca.pem",
            propiedades.get(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG)
        );
        assertEquals(
            Map.of("username", "ingesta", "password", "secreta"),
            opcionesJaas(propiedades)
        );
    }

    @Test
    void propiedadesConservanUnaContraseniaConComillasOBarras() {
        // Las credenciales se interpolan en la configuracion JAAS, que es un
        // texto con valores entre comillas
        for (String contrasenia : List.of("pa\"ss", "pa\\ss", "a\";b")) {
            Properties propiedades = ConsumidorTracking.propiedades(
                "kafka:9093",
                "grupo",
                "ingesta",
                contrasenia,
                "/certs/ca.pem"
            );

            Map<String, ?> opciones = assertDoesNotThrow(
                () -> opcionesJaas(propiedades),
                "JAAS invalido con la contrasenia " + contrasenia
            );
            assertEquals(contrasenia, opciones.get("password"));
        }
    }

    private static Map<String, ?> opcionesJaas(Properties propiedades) {
        // Kafka la interpreta asi al crear el consumidor
        List<AppConfigurationEntry> entradas = JaasContext.loadClientContext(
            Map.of(
                SaslConfigs.SASL_JAAS_CONFIG,
                new Password(
                    (String) propiedades.get(SaslConfigs.SASL_JAAS_CONFIG)
                )
            )
        ).configurationEntries();
        assertEquals(1, entradas.size());
        assertEquals(
            "org.apache.kafka.common.security.scram.ScramLoginModule",
            entradas.getFirst().getLoginModuleName()
        );
        return entradas.getFirst().getOptions();
    }
}
