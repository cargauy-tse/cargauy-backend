package uy.carga.tse.logica.evento;

import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.traza.InterceptorTraza;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;

/**
 * Registra el fin de los viajes que llevan en curso mas que el periodo maximo
 * de viaje de la configuracion. Ese fin es provisorio: si despues sincroniza
 * el chofer, su fin lo reemplaza (ver {@link ReglasEvento}).
 */
@Singleton
@Interceptors(InterceptorTraza.class)
public class FinalizacionViajes {

    private static final Logger log = LoggerFactory.getLogger(
        FinalizacionViajes.class
    );

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    EventoViajeRepositorio eventoRepositorio;

    @Inject
    EventoViajeServicioLocal servicioEventos;

    Clock reloj = Clock.systemUTC();

    // No persistente: si el servidor estaba caido, los viajes vencidos se
    // cierran en la corrida siguiente. Sin transaccion propia, para que cada
    // guia se cierre en la suya y un error no deshaga las demas.
    @Schedule(minute = "*/10", hour = "*", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void finalizar() {
        Optional<Duration> periodoMaximo = configuracionRepositorio
            .actual()
            .map(ConfiguracionSistema::getPeriodoMaximoViaje);
        if (periodoMaximo.isEmpty()) {
            log.warn("Sin configuracion: no se cierran los viajes vencidos");
            return;
        }
        Instant limite = reloj.instant().minus(periodoMaximo.get());
        int finalizados = 0;
        for (UUID guiaId : eventoRepositorio.guiasIniciadasAntesDe(
            EstadoGuia.EN_CURSO,
            limite
        )) {
            try {
                servicioEventos.finalizarPorVencimiento(guiaId);
                finalizados++;
            } catch (RuntimeException e) {
                log.warn(
                    "No se pudo finalizar el viaje de la guia {}",
                    guiaId,
                    e
                );
            }
        }
        if (finalizados > 0) {
            log.info("Se finalizaron {} viajes vencidos", finalizados);
        }
    }
}
