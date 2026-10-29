package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.data.Limit;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.MensajeSaliente;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

class PublicadorMensajesTest {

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
}
