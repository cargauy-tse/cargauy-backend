package uy.carga.tse.logica.autenticacion.gubuy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.CLOCK;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.NOW;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.entidades.TicketLoginMovil;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.ServicioJwt;
import uy.carga.tse.logica.autenticacion.Sesion;
import uy.carga.tse.logica.usuario.UsuarioMapperImpl;
import uy.carga.tse.logica.usuario.UsuarioRepositorio;

class TicketMovilServicioTest {

    private static final String VERIFIER = "verifier-de-la-app";
    private static final String CHALLENGE = GubUyLoginService.s256(VERIFIER);

    private final TicketMovilServicio servicio = new TicketMovilServicio();
    private ServicioJwt jwt;
    private Usuario usuario;
    /** Tabla simulada: id (hash del ticket) a registro. */
    private Map<String, TicketLoginMovil> tabla;

    @BeforeEach
    void preparar() {
        tabla = new HashMap<>();
        servicio.ticketRepositorio = mock(TicketMovilRepositorio.class);
        when(servicio.ticketRepositorio.insert(any())).thenAnswer(i -> {
            TicketLoginMovil t = i.getArgument(0);
            tabla.put(t.getId(), t);
            return t;
        });
        when(servicio.ticketRepositorio.findById(anyString())).thenAnswer(i ->
            Optional.ofNullable(tabla.get(i.<String>getArgument(0)))
        );
        when(servicio.ticketRepositorio.consumir(anyString())).thenAnswer(i ->
            tabla.remove(i.<String>getArgument(0)) == null ? 0 : 1
        );

        usuario = conId(new Usuario());
        usuario.setCi("12345678");
        servicio.usuarioRepositorio = mock(UsuarioRepositorio.class);
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );
        servicio.usuarioMapper = new UsuarioMapperImpl();

        jwt = mock(ServicioJwt.class);
        when(jwt.emitir(usuario.getId(), Rol.CHOFER)).thenReturn(
            new Sesion("jwt-emitido", NOW.plusSeconds(3600), Rol.CHOFER)
        );
        servicio.servicioJwt = jwt;
        servicio.reloj = CLOCK;
    }

    private String emitir() {
        return servicio.emitir(usuario.getId(), Rol.CHOFER, CHALLENGE);
    }

    private void rechaza(String ticket, String verifier) {
        var e = assertThrows(GubUyAuthException.class, () ->
            servicio.canjear(ticket, verifier)
        );
        assertEquals(CodigoError.GUBUY_TICKET_INVALIDO, e.codigo());
    }

    @Test
    void guardaSoloElHashDelTicketConSuVencimiento() {
        String ticket = emitir();

        ArgumentCaptor<TicketLoginMovil> guardado = ArgumentCaptor.forClass(
            TicketLoginMovil.class
        );
        verify(servicio.ticketRepositorio).insert(guardado.capture());
        assertEquals(
            GubUyLoginService.s256(ticket),
            guardado.getValue().getId()
        );
        assertNotEquals(ticket, guardado.getValue().getId());
        assertEquals(CHALLENGE, guardado.getValue().getChallenge());
        assertEquals(
            NOW.plus(TicketMovilServicio.VIGENCIA),
            guardado.getValue().getExpira()
        );
    }

    @Test
    void canjeaConVerificadorCorrecto() {
        DetalleSesionDto sesion = servicio.canjear(emitir(), VERIFIER);

        assertEquals("Bearer", sesion.tipo());
        assertEquals("CHOFER", sesion.rol());
        assertEquals("12345678", sesion.ci());
        assertEquals("jwt-emitido", sesion.token());
        assertEquals(0, tabla.size());
    }

    @Test
    void rechazaVerificadorIncorrectoYQuemaElTicket() {
        String ticket = emitir();
        rechaza(ticket, "otro-verifier");
        // ni con el verifier correcto se puede reintentar
        rechaza(ticket, VERIFIER);
    }

    @Test
    void rechazaTicketYaUsado() {
        String ticket = emitir();
        servicio.canjear(ticket, VERIFIER);
        rechaza(ticket, VERIFIER);
    }

    @Test
    void rechazaTicketVencido() {
        String ticket = emitir();
        servicio.reloj = Clock.fixed(
            NOW.plus(TicketMovilServicio.VIGENCIA),
            ZoneOffset.UTC
        );
        rechaza(ticket, VERIFIER);
    }

    @Test
    void rechazaTicketInexistenteSinBorrarNada() {
        rechaza("no-existe", VERIFIER);
        verify(servicio.ticketRepositorio, never()).consumir(anyString());
    }

    @Test
    void rechazaSiOtroCanjeLoConsumioAntes() {
        String ticket = emitir();
        // el registro se leyo, pero otro canje concurrente lo borro primero
        when(servicio.ticketRepositorio.consumir(anyString())).thenReturn(0);
        rechaza(ticket, VERIFIER);
    }
}
