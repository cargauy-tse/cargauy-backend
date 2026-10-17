package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.entidades.enums.Rol;

/**
 * Tickets del login movil con gub.uy. El JWT no viaja en el deep link (otra
 * app podria registrar el mismo esquema y recibirlo): el callback deja un
 * ticket de un solo uso y vida corta, y la app lo canjea junto con el verifier
 * cuyo SHA-256 envio al iniciar el login.
 */
@Local
public interface TicketMovilServicioLocal {
    /**
     * Guarda un ticket para el usuario y rol ya resueltos por el callback.
     *
     * @param challenge base64url(SHA-256(verifier)) que envio la app
     * @return el ticket en claro; en la base queda solo su hash
     */
    String emitir(UUID usuarioId, Rol rol, String challenge);

    /**
     * Consume el ticket y emite el JWT de sesion. El ticket se borra antes de
     * verificar el verifier, asi que cualquier intento lo quema.
     *
     * @throws GubUyAuthException GUBUY_TICKET_INVALIDO si el ticket no existe,
     *         ya se uso, vencio o el verifier no corresponde
     */
    DetalleSesionDto canjear(String ticket, String verifier);
}
