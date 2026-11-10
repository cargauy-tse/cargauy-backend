package uy.carga.tse.logica.viaje;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.evento.EventoViajeRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;
import uy.carga.tse.logica.tracking.PosicionAuditada;

/**
 * Recorrido real de una guia. Si el viaje termino, el que guardo la auditoria
 * de ruta en PostGIS; si todavia no se audito (o el viaje sigue en curso), las
 * posiciones de Mongo desde el inicio hasta el fin (o hasta ahora). No
 * controla permisos: lo hace quien lo llama.
 */
@Stateless
public class ConsultaRecorrido {

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    EventoViajeRepositorio eventoRepositorio;

    @Inject
    EventosTrackingRepositorio trackingRepositorio;

    @Inject
    RecorridosGuia recorridos;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    Clock reloj = Clock.systemUTC();

    /** Vacio si el viaje no empezo o no hay posiciones. */
    public Optional<RecorridoGuiaDto> de(UUID guiaId) {
        Optional<Guia> cargada = guiaRepositorio.conVehiculo(guiaId);
        if (cargada.isEmpty()) {
            return Optional.empty();
        }
        Guia guia = cargada.get();
        boolean enCurso = guia.getEstado() == EstadoGuia.EN_CURSO;
        if (!enCurso && guia.getEstado() != EstadoGuia.FINALIZADA) {
            return Optional.empty();
        }

        List<PosicionAuditada> posiciones = enCurso
            ? List.of()
            : recorridos.almacenadas(guiaId);
        if (posiciones.isEmpty()) {
            posiciones = desdeTracking(guia, enCurso);
        }
        if (posiciones.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Recorridos.aDto(posiciones, tolerancia(), enCurso));
    }

    private List<PosicionAuditada> desdeTracking(Guia guia, boolean enCurso) {
        if (guia.getVehiculo() == null) {
            return List.of();
        }
        List<EventoViaje> eventos = eventoRepositorio.deGuia(guia.getId());
        Optional<Instant> inicio = instanteDe(eventos, EventoInicio.class);
        Optional<Instant> fin = enCurso
            ? Optional.of(reloj.instant())
            : instanteDe(eventos, EventoFin.class);
        if (inicio.isEmpty() || fin.isEmpty()) {
            return List.of();
        }
        return recorridos.medir(
            guia.getId(),
            trackingRepositorio.posiciones(
                guia.getVehiculo().getMatricula(),
                inicio.get(),
                fin.get()
            )
        );
    }

    private static Optional<Instant> instanteDe(
        List<EventoViaje> eventos,
        Class<? extends EventoViaje> tipo
    ) {
        return eventos
            .stream()
            .filter(tipo::isInstance)
            .map(EventoViaje::getTimestamp)
            .findFirst();
    }

    private BigDecimal tolerancia() {
        return configuracionRepositorio
            .actual()
            .map(ConfiguracionSistema::getToleranciaDesvioRuta)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );
    }
}
