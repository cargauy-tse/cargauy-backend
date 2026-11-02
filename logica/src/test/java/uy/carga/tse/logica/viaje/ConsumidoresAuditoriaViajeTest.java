package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.enterprise.concurrent.ManagedTask;
import java.time.Duration;
import java.util.List;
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

class ConsumidoresAuditoriaViajeTest {

    private static final Map<String, String> CON_KAFKA = Map.of(
        "KAFKA_BOOTSTRAP_SERVERS",
        "localhost:9092"
    );

    private final ConsumidoresAuditoriaViaje consumidores =
        new ConsumidoresAuditoriaViaje();
    private Future<?> tareaEventos;
    private Future<?> tareaRuta;

    @BeforeEach
    void preparar() {
        consumidores.executor = mock(ManagedExecutorService.class);
        consumidores.auditoriaEventos = mock(AuditoriaEventosViaje.class);
        consumidores.auditoriaRuta = mock(AuditoriaRutaViaje.class);
        consumidores.metricas = new RegistroMetricas();
        tareaEventos = mock(Future.class);
        tareaRuta = mock(Future.class);
        when(consumidores.executor.submit(any(Runnable.class)))
            .thenAnswer(i -> tareaEventos)
            .thenAnswer(i -> tareaRuta);
    }

    @AfterEach
    void cerrarConsumidoresDeKafka() {
        for (ConsumidorMensajes consumidor : consumidores()) {
            Campos.<Consumer<?, ?>>leer(consumidor, "consumidor").close();
        }
    }

    private List<ConsumidorMensajes> consumidores() {
        return Campos.leer(consumidores, "consumidores");
    }

    private ConsumidorMensajes delGrupo(String grupo) {
        return consumidores()
            .stream()
            .filter(c -> grupo.equals(Campos.leer(c, "grupo")))
            .findFirst()
            .orElseThrow();
    }

    private static void procesar(ConsumidorMensajes consumidor, String valor) {
        Campos.<BiConsumer<String, String>>leer(
            consumidor,
            "procesador"
        ).accept("clave", valor);
    }

    @Test
    void sinKafkaNoConsumeNada() {
        consumidores.iniciar(variable -> null);

        assertTrue(consumidores().isEmpty());
        verifyNoInteractions(consumidores.executor);
    }

    @Test
    void detenerSinHaberIniciadoNoFalla() {
        consumidores.iniciar(variable -> null);

        consumidores.detener();
    }

    @Test
    void conKafkaCreaUnConsumidorPorAuditoriaEnHilosDeLargaDuracion() {
        consumidores.iniciar(CON_KAFKA::get);

        assertEquals(2, consumidores().size());
        for (ConsumidorMensajes consumidor : consumidores()) {
            assertEquals(
                Topicos.VIAJE_FINALIZADO,
                Campos.leer(consumidor, "topico")
            );
        }
        assertEquals(
            List.of(
                ConsumidoresAuditoriaViaje.GRUPO_EVENTOS,
                ConsumidoresAuditoriaViaje.GRUPO_RUTA
            ),
            consumidores()
                .stream()
                .map(c -> Campos.<String>leer(c, "grupo"))
                .toList()
        );
        ArgumentCaptor<Runnable> tareas = ArgumentCaptor.forClass(
            Runnable.class
        );
        verify(consumidores.executor, times(2)).submit(tareas.capture());
        for (Runnable tarea : tareas.getAllValues()) {
            assertEquals(
                "true",
                ((ManagedTask) tarea)
                    .getExecutionProperties()
                    .get(ManagedTask.LONGRUNNING_HINT)
            );
        }
    }

    @Test
    void cadaGrupoLlamaASuAuditoria() {
        consumidores.iniciar(CON_KAFKA::get);
        ViajeFinalizado mensaje = new ViajeFinalizado(
            UUID.randomUUID(),
            UUID.randomUUID()
        );

        procesar(
            delGrupo(ConsumidoresAuditoriaViaje.GRUPO_EVENTOS),
            mensaje.aJson()
        );
        verify(consumidores.auditoriaEventos).auditar(mensaje);
        verify(consumidores.auditoriaRuta, never()).auditar(any());

        procesar(
            delGrupo(ConsumidoresAuditoriaViaje.GRUPO_RUTA),
            mensaje.aJson()
        );
        verify(consumidores.auditoriaRuta).auditar(mensaje);
    }

    @Test
    void unMensajeMalFormadoEsInvalidoYNoLlegaALasAuditorias() {
        consumidores.iniciar(CON_KAFKA::get);

        for (ConsumidorMensajes consumidor : consumidores()) {
            assertThrows(MensajeInvalidoException.class, () ->
                procesar(consumidor, "no es json")
            );
            assertThrows(MensajeInvalidoException.class, () ->
                procesar(consumidor, null)
            );
        }
        verifyNoInteractions(
            consumidores.auditoriaEventos,
            consumidores.auditoriaRuta
        );
    }

    @Test
    void detenerCortaLosLoopsYEsperaQueTerminen() throws Exception {
        consumidores.iniciar(CON_KAFKA::get);

        consumidores.detener();

        // Con el loop ya detenido, consumir() vuelve sin leer de Kafka
        for (ConsumidorMensajes consumidor : consumidores()) {
            assertTimeoutPreemptively(
                Duration.ofSeconds(5),
                consumidor::consumir
            );
        }
        long espera = ConsumidoresAuditoriaViaje.ESPERA_CIERRE.toMillis();
        verify(tareaEventos).get(espera, TimeUnit.MILLISECONDS);
        verify(tareaRuta).get(espera, TimeUnit.MILLISECONDS);
    }

    @Test
    void siUnConsumidorNoTerminaATiempoSeCancelaYSeEsperaAlOtro()
        throws Exception {
        when(tareaEventos.get(anyLong(), any())).thenThrow(
            new TimeoutException()
        );
        consumidores.iniciar(CON_KAFKA::get);

        consumidores.detener();

        verify(tareaEventos).cancel(true);
        verify(tareaRuta).get(anyLong(), any());
        verify(tareaRuta, never()).cancel(true);
    }

    @Test
    void siUnConsumidorTerminoConErrorSeEsperaAlOtro() throws Exception {
        when(tareaEventos.get(anyLong(), any())).thenThrow(
            new ExecutionException(new IllegalStateException("roto"))
        );
        consumidores.iniciar(CON_KAFKA::get);

        consumidores.detener();

        verify(tareaEventos, never()).cancel(true);
        verify(tareaRuta).get(anyLong(), any());
    }
}
