package uy.carga.tse.logica.metricas;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.metricas.EstadoInstancia;
import uy.carga.tse.datatypes.metricas.InstanciaMetricasDto;
import uy.carga.tse.datatypes.metricas.MetricasDto;
import uy.carga.tse.logica.metricas.MetricasIngestaRepositorio.FotoIngesta;

/**
 * Junta las metricas de esta instancia (en memoria) con las que publica cada
 * instancia de ingesta en Mongo. Una foto de ingesta mas vieja que
 * {@link #VIGENCIA} (tres publicaciones perdidas) se marca STALE.
 * <p>
 * Con varias instancias de la logica, cada request ve solo la instancia que
 * la atendio.
 */
@Stateless
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class MetricasServicio implements MetricasServicioLocal {

    static final Duration VIGENCIA = Duration.ofSeconds(45);

    private static final Logger log = LoggerFactory.getLogger(
        MetricasServicio.class
    );

    @Inject
    RegistroMetricas registro;

    @Inject
    MetricasIngestaRepositorio ingestaRepositorio;

    Clock reloj = Clock.systemUTC();

    @Override
    public MetricasDto obtener() {
        Instant ahora = reloj.instant();
        InstanciaMetricasDto logica = new InstanciaMetricasDto(
            registro.instancia(),
            EstadoInstancia.UP,
            registro.inicio(),
            ahora,
            registro.fotos()
        );
        return new MetricasDto(ahora, logica, ingesta(ahora));
    }

    // Si Mongo no responde se devuelven igual las de la logica: es justo
    // cuando mas sirven
    private List<InstanciaMetricasDto> ingesta(Instant ahora) {
        try {
            return ingestaRepositorio
                .todas()
                .stream()
                .map(foto -> aInstancia(foto, ahora))
                .toList();
        } catch (RuntimeException e) {
            log.warn(
                "No se pudieron leer las metricas de la ingesta: {}",
                e.getMessage()
            );
            return null;
        }
    }

    static InstanciaMetricasDto aInstancia(FotoIngesta foto, Instant ahora) {
        boolean vigente =
            foto.tomadaEn() != null &&
            foto.tomadaEn().isAfter(ahora.minus(VIGENCIA));
        return new InstanciaMetricasDto(
            foto.instancia(),
            vigente ? EstadoInstancia.UP : EstadoInstancia.STALE,
            foto.inicio(),
            foto.tomadaEn(),
            foto.mediciones()
        );
    }
}
