package uy.carga.tse.logica.viaje;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.enterprise.concurrent.ManagedExecutors;
import jakarta.enterprise.concurrent.ManagedTask;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.logica.mensajeria.ConsumidorMensajes;
import uy.carga.tse.logica.mensajeria.KafkaConfig;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.metricas.RegistroMetricas;

/**
 * Consume el topico viaje-finalizado con un grupo por caso de uso: cada uno
 * lleva su propio offset, asi que si una auditoria falla y reintenta, la
 * otra sigue con los mensajes siguientes. Todas las instancias del nucleo
 * usan los mismos grupos y Kafka les reparte las particiones.
 * <p>
 * Sin {@code KAFKA_BOOTSTRAP_SERVERS} no consume nada (ver
 * {@link KafkaConfig}).
 */
@Singleton
@Startup
public class ConsumidoresAuditoriaViaje {

    static final String GRUPO_EVENTOS = "auditoria-eventos-viaje";
    static final String GRUPO_RUTA = "auditoria-ruta-viaje";

    // Si un consumidor esta en la espera de un reintento, se lo interrumpe
    static final Duration ESPERA_CIERRE = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(
        ConsumidoresAuditoriaViaje.class
    );

    @Resource
    ManagedExecutorService executor;

    @Inject
    AuditoriaEventosViaje auditoriaEventos;

    @Inject
    AuditoriaRutaViaje auditoriaRuta;

    @Inject
    RegistroMetricas metricas;

    private final List<ConsumidorMensajes> consumidores = new ArrayList<>();
    private final List<Future<?>> tareas = new ArrayList<>();

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        KafkaConfig config = KafkaConfig.fromLookup(entorno);
        if (!config.configurado()) {
            log.info(
                "Auditoria de viajes desactivada: falta KAFKA_BOOTSTRAP_SERVERS"
            );
            return;
        }
        consumidores.add(
            ConsumidorMensajes.crear(
                config,
                Topicos.VIAJE_FINALIZADO,
                GRUPO_EVENTOS,
                (clave, valor) ->
                    auditoriaEventos.auditar(ViajeFinalizado.desdeJson(valor)),
                metricas.medicion(GRUPO_EVENTOS)
            )
        );
        consumidores.add(
            ConsumidorMensajes.crear(
                config,
                Topicos.VIAJE_FINALIZADO,
                GRUPO_RUTA,
                (clave, valor) ->
                    auditoriaRuta.auditar(ViajeFinalizado.desdeJson(valor)),
                metricas.medicion(GRUPO_RUTA)
            )
        );
        // PostConstruct es sincronico y el EAR no termina de desplegar hasta
        // que vuelve: los loops corren en hilos del executor
        for (ConsumidorMensajes consumidor : consumidores) {
            tareas.add(
                executor.submit(
                    ManagedExecutors.managedTask(
                        consumidor::consumir,
                        Map.of(ManagedTask.LONGRUNNING_HINT, "true"),
                        null
                    )
                )
            );
        }
    }

    @PreDestroy
    void detener() {
        consumidores.forEach(ConsumidorMensajes::detener);
        for (Future<?> tarea : tareas) {
            try {
                tarea.get(ESPERA_CIERRE.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (TimeoutException e) {
                tarea.cancel(true);
            } catch (ExecutionException e) {
                log.warn("Un consumidor de auditoria no se cerro bien", e);
            }
        }
    }
}
