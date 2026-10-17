package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.entidades.TicketLoginMovil;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.ServicioJwt;
import uy.carga.tse.logica.usuario.UsuarioMapper;
import uy.carga.tse.logica.usuario.UsuarioRepositorio;

@Stateless
public class TicketMovilServicio implements TicketMovilServicioLocal {

    static final Duration VIGENCIA = Duration.ofSeconds(60);

    private static final Logger log = LoggerFactory.getLogger(
        TicketMovilServicio.class
    );

    @Inject
    TicketMovilRepositorio ticketRepositorio;

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    UsuarioMapper usuarioMapper;

    @Inject
    ServicioJwt servicioJwt;

    Clock reloj = Clock.systemUTC();

    @Override
    public String emitir(UUID usuarioId, Rol rol, String challenge) {
        String ticket = GubUyLoginService.randomToken();
        TicketLoginMovil registro = new TicketLoginMovil();
        registro.setId(GubUyLoginService.s256(ticket));
        registro.setUsuarioId(usuarioId);
        registro.setRol(rol);
        registro.setChallenge(challenge);
        registro.setExpira(reloj.instant().plus(VIGENCIA));
        ticketRepositorio.insert(registro);
        return ticket;
    }

    // Sin transaccion propia: el borrado del ticket hace commit en la del
    // repositorio, y la excepcion de un verifier incorrecto (rollback=true) no
    // lo deshace. Asi un intento fallido quema el ticket.
    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public DetalleSesionDto canjear(String ticket, String verifier) {
        String id = GubUyLoginService.s256(ticket);
        TicketLoginMovil registro = ticketRepositorio.findById(id).orElse(null);
        if (registro == null || ticketRepositorio.consumir(id) != 1) {
            throw invalido("no existe o ya se uso");
        }
        if (!registro.getExpira().isAfter(reloj.instant())) {
            throw invalido("vencido");
        }
        boolean verifierCorrecto = MessageDigest.isEqual(
            GubUyLoginService.s256(verifier).getBytes(
                StandardCharsets.US_ASCII
            ),
            registro.getChallenge().getBytes(StandardCharsets.US_ASCII)
        );
        if (!verifierCorrecto) {
            throw invalido("el verifier no corresponde al challenge");
        }
        Usuario usuario = usuarioRepositorio
            .findById(registro.getUsuarioId())
            .orElseThrow(() -> invalido("el usuario ya no existe"));
        return usuarioMapper.aDetalle(
            servicioJwt.emitir(usuario.getId(), registro.getRol()),
            usuario
        );
    }

    /** Un unico codigo para todos los casos: el cliente no distingue el motivo. */
    private static GubUyAuthException invalido(String motivo) {
        log.warn("Canje de ticket movil rechazado: {}", motivo);
        return new GubUyAuthException(
            CodigoError.GUBUY_TICKET_INVALIDO,
            "Ticket de login movil invalido: " + motivo
        );
    }
}
