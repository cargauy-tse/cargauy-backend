package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.enterprise.concurrent.ManagedTask;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import org.apache.kafka.clients.consumer.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.logica.mensajeria.ConsumidorMensajes;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.metricas.RegistroMetricas;
import uy.carga.tse.logica.testsupport.Campos;

class ConsumidorInfraccionesConfirmadasTest {

    private static final Map<String, String> CON_KAFKA = Map.of(
        "KAFKA_BOOTSTRAP_SERVERS",
        "localhost:9092"
    );

    private final ConsumidorInfraccionesConfirmadas consumidor =
        new ConsumidorInfraccionesConfirmadas();
    private Future<?> tarea;

    @BeforeEach
    void preparar() {
        consumidor.executor = mock(ManagedExecutorService.class);
        consumidor.infraccionRecurrenteServicio = mock(
            InfraccionRecurrenteServicioLocal.class
        );
        consumidor.metricas = new RegistroMetricas();
        tarea = mock(Future.class);
        when(consumidor.executor.submit(any(Runnable.class))).thenAnswer(
            i -> tarea
        );
    }

    @AfterEach
    void cerrarConsumidorDeKafka() {
        ConsumidorMensajes mensajes = mensajes();
        if (mensajes != null) {
            Campos.<Consumer<?, ?>>leer(mensajes, "consumidor").close();
        }
    }

    private ConsumidorMensajes mensajes() {
        return Campos.leer(consumidor, "consumidor");
    }

    private void procesar(String valor) {
        Campos.<BiConsumer<String, String>>leer(
            mensajes(),
            "procesador"
        ).accept("empresa", valor);
    }

    @Test
    void sinKafkaNoConsumeNiFallaAlDetener() {
        consumidor.iniciar(variable -> null);

        assertNull(mensajes());
        verifyNoInteractions(consumidor.executor);
        consumidor.detener();
    }

    @Test
    void conKafkaConsumeElTopicoConSuGrupoEnUnHiloDeLargaDuracion() {
        consumidor.iniciar(CON_KAFKA::get);

        assertEquals(
            Topicos.INFRACCION_CONFIRMADA,
            Campos.leer(mensajes(), "topico")
        );
        assertEquals(
            ConsumidorInfraccionesConfirmadas.GRUPO,
            Campos.leer(mensajes(), "grupo")
        );
        ArgumentCaptor<Runnable> enviada = ArgumentCaptor.forClass(
            Runnable.class
        );
        verify(consumidor.executor).submit(enviada.capture());
        assertEquals(
            "true",
            ((ManagedTask) enviada.getValue())
                .getExecutionProperties()
                .get(ManagedTask.LONGRUNNING_HINT)
        );
    }

    @Test
    void verificaLaRecurrenciaDeLaInfraccionDelMensaje() {
        consumidor.iniciar(CON_KAFKA::get);
        UUID infraccionId = UUID.randomUUID();

        procesar(new InfraccionConfirmada(infraccionId).aJson());

        verify(consumidor.infraccionRecurrenteServicio).verificar(infraccionId);
    }

    @Test
    void unMensajeMalFormadoEsInvalido() {
        consumidor.iniciar(CON_KAFKA::get);

        assertThrows(MensajeInvalidoException.class, () -> procesar("{}"));
        assertThrows(MensajeInvalidoException.class, () -> procesar(null));
        verifyNoInteractions(consumidor.infraccionRecurrenteServicio);
    }

    @Test
    void unErrorDeLaVerificacionSePropagaParaReintentar() {
        consumidor.iniciar(CON_KAFKA::get);
        UUID infraccionId = UUID.randomUUID();
        doThrow(new IllegalStateException("base caida"))
            .when(consumidor.infraccionRecurrenteServicio)
            .verificar(infraccionId);

        assertThrows(IllegalStateException.class, () ->
            procesar(new InfraccionConfirmada(infraccionId).aJson())
        );
    }

    @Test
    void detenerCortaElLoopYEsperaQueTermine() throws Exception {
        consumidor.iniciar(CON_KAFKA::get);

        consumidor.detener();

        assertTimeoutPreemptively(Duration.ofSeconds(5), mensajes()::consumir);
        verify(tarea).get(
            ConsumidorInfraccionesConfirmadas.ESPERA_CIERRE.toMillis(),
            TimeUnit.MILLISECONDS
        );
        verify(tarea, never()).cancel(true);
    }

    @Test
    void siNoTerminaATiempoSeCancela() throws Exception {
        when(tarea.get(anyLong(), any())).thenThrow(new TimeoutException());
        consumidor.iniciar(CON_KAFKA::get);

        consumidor.detener();

        verify(tarea).cancel(true);
    }

    @Test
    void siTerminoConErrorNoFallaAlDetener() throws Exception {
        when(tarea.get(anyLong(), any())).thenThrow(
            new ExecutionException(new IllegalStateException("roto"))
        );
        consumidor.iniciar(CON_KAFKA::get);

        consumidor.detener();

        verify(tarea, never()).cancel(true);
    }
}
