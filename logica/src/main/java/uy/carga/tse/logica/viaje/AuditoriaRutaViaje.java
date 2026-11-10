package uy.carga.tse.logica.viaje;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.RutaGuia;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.guia.RutaGuiaRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;
import uy.carga.tse.logica.tracking.PosicionTracking;

/**
 * Copia a PostGIS las posiciones que reporto el Sistema de Tracking entre el
 * inicio y el fin del viaje ({@link RecorridosGuia}), las compara con la ruta
 * esperada de la guia ({@link RutaGuia}, calculada al crearla) y registra un
 * Desvio de ruta si alguna supera la tolerancia (DA011). Cada auditoria
 * reemplaza el recorrido guardado, asi que corresponde al fin vigente.
 */
@Stateless
public class AuditoriaRutaViaje {

    private static final Logger log = LoggerFactory.getLogger(
        AuditoriaRutaViaje.class
    );

    @Inject
    ViajesAuditables viajes;

    @Inject
    RutaGuiaRepositorio rutaRepositorio;

    @Inject
    EventosTrackingRepositorio trackingRepositorio;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    InfraccionServicioLocal infraccionServicio;

    @Inject
    RecorridosGuia recorridos;

    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public void auditar(ViajeFinalizado mensaje) {
        Optional<ViajeAuditable> cargado = viajes.cargar(mensaje);
        if (cargado.isEmpty()) {
            return;
        }
        ViajeAuditable viaje = cargado.get();
        List<PosicionTracking> posiciones = trackingRepositorio.posiciones(
            viaje.vehiculo().getMatricula(),
            viaje.inicio().getTimestamp(),
            viaje.fin().getTimestamp()
        );
        // Se guarda aunque la guia no tenga ruta esperada, para mostrarlo
        recorridos.reemplazar(mensaje.guiaId(), posiciones);

        Optional<RutaGuia> ruta = rutaRepositorio.findById(mensaje.guiaId());
        if (ruta.isEmpty()) {
            // Guias creadas antes de que se guardara la ruta (V21)
            log.warn(
                "La guia {} no tiene ruta esperada: no se audita su ruta",
                mensaje.guiaId()
            );
            return;
        }
        BigDecimal tolerancia = configuracionRepositorio
            .actual()
            .map(ConfiguracionSistema::getToleranciaDesvioRuta)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );

        Optional<NuevaInfraccion> desvio = ReglasAuditoriaViaje.desvioDeRuta(
            viaje,
            ruta.get().getTrazado(),
            recorridos.almacenadas(mensaje.guiaId()),
            tolerancia
        );
        desvio.ifPresent(infraccionServicio::registrar);
        log.info(
            "Auditoria de ruta de la guia {}: {} posiciones, {}",
            mensaje.guiaId(),
            posiciones.size(),
            desvio.isPresent() ? "con desvio" : "sin desvio"
        );
    }
}
