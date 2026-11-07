package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.data.Limit;
import jakarta.ejb.TimerConfig;
import jakarta.ejb.TimerService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.errors.SerializationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.MensajeSaliente;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

class PublicadorMensajesTest {

    private static final String TRACEPARENT =
        "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    private static final Instant AHORA = Instant.parse("2026-10-20T12:00:00Z");

    private final PublicadorMensajes publicador = new PublicadorMensajes();

    @BeforeEach
    void preparar() {
        publicador.mensajeRepositorio = mock(MensajeSalienteRepositorio.class);
        publicador.ejecucionRepositorio = mock(EjecucionTareaRepositorio.class);
        publicador.reloj = new MutableClock(AHORA);
        when(
            publicador.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenReturn(1);
    }

    private void pendientes(MensajeSaliente... mensajes) {
        when(publicador.mensajeRepositorio.pendientes(any(Limit.class)))
            .thenReturn(List.of(mensajes))
            .thenReturn(List.of());
    }

    private static MensajeSaliente mensaje(String clave) {
        MensajeSaliente mensaje = conId(new MensajeSaliente());
        mensaje.setTopico(Topicos.VIAJE_FINALIZADO);
        mensaje.setClave(clave);
        mensaje.setValor("{\"clave\":\"" + clave + "\"}");
        return mensaje;
    }

    @Test
    void publicaLosPendientesEnOrdenYLosBorra() {
        MockProducer<String, String> kafka = new MockProducer<>(
            true,
            null,
            new StringSerializer(),
            new StringSerializer()
        );
        publicador.productor = kafka;
        MensajeSaliente primero = mensaje("a");
        MensajeSaliente segundo = mensaje("b");
        pendientes(primero, segundo);

        assertEquals(2, publicador.publicar());

        assertEquals(
            List.of("a", "b"),
            kafka
                .history()
                .stream()
                .map(r -> r.key())
                .toList()
        );
        assertEquals(
            Topicos.VIAJE_FINALIZADO,
            kafka.history().getFirst().topic()
        );
        verify(publicador.mensajeRepositorio).delete(primero);
        verify(publicador.mensajeRepositorio).delete(segundo);
        verify(publicador.ejecucionRepositorio).finalizar(
            eq(PublicadorMensajes.TAREA),
            any(),
            any()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void siKafkaNoRespondeDejaElMensajeEnLaOutbox() {
        Producer<String, String> kafka = mock(Producer.class);
        when(kafka.send(any())).thenReturn(
            CompletableFuture.failedFuture(new TimeoutException("sin broker"))
        );
        publicador.productor = kafka;
        MensajeSaliente mensaje = mensaje("a");
        pendientes(mensaje, mensaje("b"));

        assertEquals(0, publicador.publicar());

        verify(kafka).send(any());
        verify(publicador.mensajeRepositorio, never()).delete(any());
        verify(publicador.ejecucionRepositorio).liberar(
            eq(PublicadorMensajes.TAREA),
            any()
        );
        verify(publicador.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void noPublicaSiOtraInstanciaTieneLaTarea() {
        when(
            publicador.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenReturn(0);
        when(
            publicador.ejecucionRepositorio.porNombre(PublicadorMensajes.TAREA)
        ).thenReturn(Optional.of(new EjecucionTarea()));

        assertEquals(-1, publicador.publicar());

        verify(publicador.mensajeRepositorio, never()).pendientes(any());
    }

    private MockProducer<String, String> kafkaQueConfirma() {
        MockProducer<String, String> kafka = new MockProducer<>(
            true,
            null,
            new StringSerializer(),
            new StringSerializer()
        );
        publicador.productor = kafka;
        return kafka;
    }

    @Test
    void mandaLaTrazaDelMensajeComoHeader() {
        MockProducer<String, String> kafka = kafkaQueConfirma();
        MensajeSaliente conTraza = mensaje("a");
        conTraza.setTraceparent(TRACEPARENT);
        pendientes(conTraza, mensaje("b"));

        publicador.publicar();

        Header header = kafka
            .history()
            .getFirst()
            .headers()
            .lastHeader(Traza.HEADER);
        assertEquals(
            TRACEPARENT,
            new String(header.value(), StandardCharsets.UTF_8)
        );
        assertNull(kafka.history().get(1).headers().lastHeader(Traza.HEADER));
    }

    @Test
    void sinKafkaConfiguradoNoCreaProductorNiTimer() {
        publicador.timerService = mock(TimerService.class);

        publicador.iniciar(variable -> null);

        assertNull(publicador.productor);
        verifyNoInteractions(publicador.timerService);
        assertDoesNotThrow(publicador::detener);
    }

    @Test
    void conKafkaProgramaUnTimerNoPersistente() {
        publicador.timerService = mock(TimerService.class);

        publicador.iniciar(
            Map.of(
                "KAFKA_BOOTSTRAP_SERVERS",
                "localhost:9092",
                "KAFKA_PUBLICACION_SEGUNDOS",
                "7"
            )::get
        );
        try {
            assertNotNull(publicador.productor);
            ArgumentCaptor<TimerConfig> config = ArgumentCaptor.forClass(
                TimerConfig.class
            );
            verify(publicador.timerService).createIntervalTimer(
                eq(PublicadorMensajes.DEMORA_INICIAL.toMillis()),
                eq(7000L),
                config.capture()
            );
            assertEquals(PublicadorMensajes.TAREA, config.getValue().getInfo());
            assertFalse(config.getValue().isPersistent());
        } finally {
            publicador.detener();
        }
    }

    @Test
    void propiedadesEsperanLaConfirmacionDeTodasLasReplicas() {
        Properties propiedades = PublicadorMensajes.propiedades("kafka:9092");

        assertEquals(
            "kafka:9092",
            propiedades.get(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG)
        );
        assertEquals("all", propiedades.get(ProducerConfig.ACKS_CONFIG));
        assertTrue(
            (Boolean) propiedades.get(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG)
        );
    }

    @Test
    void tomaYFinalizaElArriendoConLosMismosInstantes() {
        publicador.reloj = new MutableClock(
            Instant.parse("2026-10-20T12:00:00.123456789Z")
        );
        kafkaQueConfirma();
        pendientes();

        publicador.publicar();

        Instant inicio = Instant.parse("2026-10-20T12:00:00.123456Z");
        Instant arriendo = Instant.parse("2026-10-20T12:05:00.123Z");
        verify(publicador.ejecucionRepositorio).tomar(
            PublicadorMensajes.TAREA,
            inicio,
            arriendo
        );
        verify(publicador.ejecucionRepositorio).finalizar(
            PublicadorMensajes.TAREA,
            inicio,
            arriendo
        );
        verify(publicador.ejecucionRepositorio, never()).liberar(any(), any());
    }

    @Test
    void sinPendientesFinalizaSinPublicar() {
        MockProducer<String, String> kafka = kafkaQueConfirma();
        pendientes();

        assertEquals(0, publicador.publicar());

        assertTrue(kafka.history().isEmpty());
        verify(publicador.ejecucionRepositorio).finalizar(
            eq(PublicadorMensajes.TAREA),
            any(),
            any()
        );
    }

    @Test
    void publicaVariosLotesHastaVaciarLaOutbox() {
        MockProducer<String, String> kafka = kafkaQueConfirma();
        List<MensajeSaliente> lleno = IntStream.range(
            0,
            PublicadorMensajes.LOTE
        )
            .mapToObj(i -> mensaje("m" + i))
            .toList();
        when(publicador.mensajeRepositorio.pendientes(any(Limit.class)))
            .thenReturn(lleno)
            .thenReturn(List.of(mensaje("ultimo")))
            .thenReturn(List.of());

        assertEquals(PublicadorMensajes.LOTE + 1, publicador.publicar());

        assertEquals(PublicadorMensajes.LOTE + 1, kafka.history().size());
        verify(publicador.mensajeRepositorio, times(2)).pendientes(
            Limit.of(PublicadorMensajes.LOTE)
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void siFallaUnMensajeConservaLosYaPublicadosYDejaElRestoEnLaOutbox() {
        Producer<String, String> kafka = mock(Producer.class);
        when(kafka.send(any()))
            .thenReturn(
                CompletableFuture.completedFuture(mock(RecordMetadata.class))
            )
            .thenReturn(
                CompletableFuture.failedFuture(
                    new TimeoutException("sin broker")
                )
            );
        publicador.productor = kafka;
        MensajeSaliente primero = mensaje("a");
        MensajeSaliente segundo = mensaje("b");
        MensajeSaliente tercero = mensaje("c");
        pendientes(primero, segundo, tercero);

        assertEquals(1, publicador.publicar());

        verify(publicador.mensajeRepositorio).delete(primero);
        verify(publicador.mensajeRepositorio, never()).delete(segundo);
        verify(publicador.mensajeRepositorio, never()).delete(tercero);
        verify(kafka, times(2)).send(any());
        verify(publicador.ejecucionRepositorio).liberar(
            eq(PublicadorMensajes.TAREA),
            any()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void unErrorAlEnviarSeTrataComoMensajeNoPublicado() {
        Producer<String, String> kafka = mock(Producer.class);
        when(kafka.send(any())).thenThrow(
            new SerializationException("no serializa")
        );
        publicador.productor = kafka;
        pendientes(mensaje("a"));

        assertEquals(0, publicador.publicar());

        verify(publicador.mensajeRepositorio, never()).delete(any());
        verify(publicador.ejecucionRepositorio).liberar(
            eq(PublicadorMensajes.TAREA),
            any()
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void siLoInterrumpenMientrasEsperaAlBrokerCortaYConservaLaInterrupcion()
        throws Exception {
        Producer<String, String> kafka = mock(Producer.class);
        Future<RecordMetadata> confirmacion = mock(Future.class);
        when(confirmacion.get(anyLong(), any())).thenThrow(
            new InterruptedException()
        );
        when(kafka.send(any())).thenReturn(confirmacion);
        publicador.productor = kafka;
        pendientes(mensaje("a"), mensaje("b"));

        try {
            assertEquals(0, publicador.publicar());

            assertTrue(Thread.currentThread().isInterrupted());
            verify(kafka, times(1)).send(any());
            verify(publicador.mensajeRepositorio, never()).delete(any());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void siFallaElBorradoLiberaElArriendo() {
        kafkaQueConfirma();
        MensajeSaliente mensaje = mensaje("a");
        pendientes(mensaje);
        doThrow(new IllegalStateException("base caida"))
            .when(publicador.mensajeRepositorio)
            .delete(mensaje);

        assertThrows(IllegalStateException.class, publicador::publicar);

        verify(publicador.ejecucionRepositorio).liberar(
            eq(PublicadorMensajes.TAREA),
            any()
        );
        verify(publicador.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void alVencerNoDejaEscaparExcepciones() {
        when(
            publicador.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenThrow(new IllegalStateException("base caida"));

        assertDoesNotThrow(publicador::alVencer);
    }

    @Test
    void sinLaFilaDeLaTareaNoPublica() {
        when(
            publicador.ejecucionRepositorio.tomar(anyString(), any(), any())
        ).thenReturn(0);
        when(
            publicador.ejecucionRepositorio.porNombre(PublicadorMensajes.TAREA)
        ).thenReturn(Optional.empty());

        assertEquals(-1, publicador.publicar());

        verify(publicador.mensajeRepositorio, never()).pendientes(any());
        verify(publicador.ejecucionRepositorio, never()).liberar(any(), any());
    }
}
