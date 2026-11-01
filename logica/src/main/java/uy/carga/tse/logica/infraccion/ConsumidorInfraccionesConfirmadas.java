package uy.carga.tse.logica.infraccion;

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
 * Consume el topico infraccion-confirmada y verifica las infracciones
 * recurrentes de cada infraccion confirmada. Todas las instancias del nucleo
 * usan el mismo grupo y Kafka les reparte las particiones.
 * <p>
 * Sin {@code KAFKA_BOOTSTRAP_SERVERS} no consume nada (ver
 * {@link KafkaConfig}).
 */
@Singleton
@Startup
public class ConsumidorInfraccionesConfirmadas {

    static final String GRUPO = "infracciones-recurrentes";

    // Si el consumidor esta en la espera de un reintento, se lo interrumpe
    static final Duration ESPERA_CIERRE = Duration.ofSeconds(10);

    private static final Logger log = LoggerFactory.getLogger(
        ConsumidorInfraccionesConfirmadas.class
    );

    @Resource
    ManagedExecutorService executor;

    @Inject
    InfraccionRecurrenteServicioLocal infraccionRecurrenteServicio;

    @Inject
    RegistroMetricas metricas;

    private ConsumidorMensajes consumidor;
    private Future<?> tarea;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        KafkaConfig config = KafkaConfig.fromLookup(entorno);
        if (!config.configurado()) {
            log.info(
                "Verificacion de infracciones recurrentes desactivada: falta" +
                    " KAFKA_BOOTSTRAP_SERVERS"
            );
            return;
        }
        consumidor = ConsumidorMensajes.crear(
            config,
            Topicos.INFRACCION_CONFIRMADA,
            GRUPO,
            (clave, valor) ->
                infraccionRecurrenteServicio.verificar(
                    InfraccionConfirmada.desdeJson(valor).infraccionId()
                ),
            metricas.medicion(GRUPO)
        );
        // PostConstruct es sincronico y el EAR no termina de desplegar hasta
        // que vuelve: el loop corre en un hilo del executor
        tarea = executor.submit(
            ManagedExecutors.managedTask(
                consumidor::consumir,
                Map.of(ManagedTask.LONGRUNNING_HINT, "true"),
                null
            )
        );
    }

    @PreDestroy
    void detener() {
        if (consumidor == null) {
            return;
        }
        consumidor.detener();
        try {
            tarea.get(ESPERA_CIERRE.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException e) {
            tarea.cancel(true);
        } catch (ExecutionException e) {
            log.warn(
                "El consumidor de infracciones confirmadas no se cerro bien",
                e
            );
        }
    }
}
