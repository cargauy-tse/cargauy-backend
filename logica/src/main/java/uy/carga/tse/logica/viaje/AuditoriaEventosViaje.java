package uy.carga.tse.logica.viaje;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.pesaje.ConsultaPesajes;
import uy.carga.tse.logica.pesaje.SistemaBalanzas;

/**
 * Al finalizar un viaje busca
 * Secuencia de eventos imposible, Exceso de carga implicito y Evento no
 * notificado (ver {@link ReglasAuditoriaViaje}).
 * <p>
 * Los pesajes se piden a todos los nodos de balanzas registrados. Si alguno
 * no responde, Evento no notificado se audita con los pesajes de los demas y
 * queda un warning con la guia y los nodos que faltaron (puede escaparse una
 * infraccion, pero no se genera ninguna injusta). Si no responde ninguno, las
 * dos primeras ya quedaron registradas y la excepcion hace que el consumidor
 * reintente el mensaje: en el reintento esas dos no se duplican (clave del
 * hecho) y se vuelve a pedir los pesajes. Sin nodos de balanzas registrados,
 * Evento no notificado no se audita.
 */
@Stateless
public class AuditoriaEventosViaje {

    // Los pesajes se piden por dia calendario de Uruguay
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    private static final Logger log = LoggerFactory.getLogger(
        AuditoriaEventosViaje.class
    );

    @Inject
    ViajesAuditables viajes;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    SistemaBalanzas balanzas;

    @Inject
    InfraccionServicioLocal infraccionServicio;

    /**
     * Sin transaccion propia: cada infraccion se registra en la suya, asi lo
     * ya registrado no se deshace si falla lo que sigue.
     */
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public void auditar(ViajeFinalizado mensaje) {
        Optional<ViajeAuditable> cargado = viajes.cargar(mensaje);
        if (cargado.isEmpty()) {
            return;
        }
        ViajeAuditable viaje = cargado.get();
        ConfiguracionSistema configuracion = configuracion();

        int detectadas = 0;
        detectadas += registrar(ReglasAuditoriaViaje.secuenciaImposible(viaje));
        detectadas += registrar(
            ReglasAuditoriaViaje.excesoImplicito(
                viaje,
                configuracion.getToleranciaExcesoCarga()
            )
        );

        if (balanzas.configurado()) {
            ConsultaPesajes consulta = balanzas.pesajesDe(
                viaje.vehiculo().getMatricula(),
                LocalDate.ofInstant(viaje.inicio().getTimestamp(), ZONA),
                LocalDate.ofInstant(viaje.fin().getTimestamp(), ZONA)
            );
            if (!consulta.completa()) {
                // Con pesajes de menos la regla solo puede dejar de detectar
                // (entre dos pesajes no consecutivos quedan todos los eventos
                // del medio): no genera infracciones injustas. Se deja
                // constancia de que esta guia se audito incompleta
                log.warn(
                    "Evento no notificado de la guia {} auditado sin los" +
                        " pesajes de los nodos {}",
                    mensaje.guiaId(),
                    consulta.nodosSinRespuesta()
                );
            }
            detectadas += registrar(
                ReglasAuditoriaViaje.eventoNoNotificado(
                    viaje,
                    consulta.pesajes(),
                    configuracion.getToleranciaDiferenciaPesoBalanzas()
                )
            );
        } else {
            log.debug(
                "Sin nodos de balanzas: no se audita Evento no notificado" +
                    " de la guia {}",
                mensaje.guiaId()
            );
        }
        log.info(
            "Auditoria de eventos de la guia {}: {} infracciones",
            mensaje.guiaId(),
            detectadas
        );
    }

    private int registrar(Optional<NuevaInfraccion> infraccion) {
        infraccion.ifPresent(infraccionServicio::registrar);
        return infraccion.isPresent() ? 1 : 0;
    }

    private ConfiguracionSistema configuracion() {
        return configuracionRepositorio
            .actual()
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );
    }
}
