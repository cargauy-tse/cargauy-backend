package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.inject.Inject;
import java.time.Instant;

/**
 * Borra los tickets del login movil que vencieron sin canjearse (la app se
 * cerro o el usuario abandono el login). El canje ya rechaza los vencidos;
 * esto solo evita que la tabla crezca.
 */
@Singleton
public class LimpiezaTicketsMovil {

    @Inject
    TicketMovilRepositorio ticketRepositorio;

    // Una vez por dia alcanza: el canje ya rechaza los vencidos. No
    // persistente: si el servidor estaba caido, se limpia en la corrida
    // siguiente
    @Schedule(hour = "4", timezone = "America/Montevideo", persistent = false)
    void limpiar() {
        ticketRepositorio.eliminarVencidos(Instant.now());
    }
}
