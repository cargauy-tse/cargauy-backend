package uy.carga.tse.logica.viaje;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.evento.EventoViajeRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

/**
 * Carga el viaje de un mensaje {@link ViajeFinalizado} y verifica las
 * precondiciones comunes de las auditorias (3.4.2 y 3.4.4): la guia esta
 * FINALIZADA, tiene vehiculo y exactamente un inicio y un fin, y ese fin es
 * el del mensaje.
 */
@ApplicationScoped
public class ViajesAuditables {

    private static final Logger log = LoggerFactory.getLogger(
        ViajesAuditables.class
    );

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    EventoViajeRepositorio eventoRepositorio;

    /**
     * @return vacio si el mensaje esta obsoleto (la guia ya tiene otro fin):
     *         no hay nada que auditar con el
     * @throws MensajeInvalidoException si la guia no existe o no cumple las
     *         precondiciones: el mensaje no se va a poder procesar nunca
     */
    public Optional<ViajeAuditable> cargar(ViajeFinalizado mensaje) {
        Guia guia = guiaRepositorio
            .conVehiculo(mensaje.guiaId())
            .orElseThrow(() ->
                new MensajeInvalidoException(
                    "la guia " + mensaje.guiaId() + " no existe"
                )
            );
        if (guia.getEstado() != EstadoGuia.FINALIZADA) {
            throw new MensajeInvalidoException(
                "la guia " + guia.getId() + " esta " + guia.getEstado()
            );
        }
        if (guia.getVehiculo() == null) {
            throw new MensajeInvalidoException(
                "la guia " + guia.getId() + " no tiene vehiculo"
            );
        }

        List<EventoViaje> eventos = eventoRepositorio.deGuia(guia.getId());
        EventoInicio inicio = unico(eventos, EventoInicio.class, guia);
        EventoFin fin = unico(eventos, EventoFin.class, guia);
        if (!fin.getId().equals(mensaje.finId())) {
            log.debug(
                "Mensaje obsoleto de la guia {}: el fin {} fue reemplazado" +
                    " por {}",
                guia.getId(),
                mensaje.finId(),
                fin.getId()
            );
            return Optional.empty();
        }
        return Optional.of(
            new ViajeAuditable(guia, guia.getVehiculo(), inicio, fin, eventos)
        );
    }

    private static <T extends EventoViaje> T unico(
        List<EventoViaje> eventos,
        Class<T> tipo,
        Guia guia
    ) {
        List<T> encontrados = eventos
            .stream()
            .filter(tipo::isInstance)
            .map(tipo::cast)
            .toList();
        if (encontrados.size() != 1) {
            throw new MensajeInvalidoException(
                "la guia " +
                    guia.getId() +
                    " tiene " +
                    encontrados.size() +
                    " eventos " +
                    tipo.getSimpleName()
            );
        }
        return encontrados.getFirst();
    }
}
