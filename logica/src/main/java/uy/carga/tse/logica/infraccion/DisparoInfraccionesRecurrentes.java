package uy.carga.tse.logica.infraccion;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

/**
 * Dispara la verificacion de infracciones recurrentes cuando se confirma una
 * infraccion. Solo si la transaccion de la resolucion se confirmo
 * (AFTER_SUCCESS): asi la verificacion ve la infraccion CONFIRMADA y no corre
 * si la resolucion se deshizo. La verificacion es asincronica (ver
 * {@link InfraccionRecurrenteServicio#verificar}), asi que la resolucion no
 * la espera.
 */
@ApplicationScoped
public class DisparoInfraccionesRecurrentes {

    @Inject
    InfraccionRecurrenteServicioLocal infraccionRecurrenteServicio;

    void alConfirmar(
        @Observes(
            during = TransactionPhase.AFTER_SUCCESS
        ) InfraccionConfirmada evento
    ) {
        infraccionRecurrenteServicio.verificar(evento.infraccionId());
    }
}
