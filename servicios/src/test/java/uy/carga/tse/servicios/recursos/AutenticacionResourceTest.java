package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.AutenticacionServicioLocal;
import uy.carga.tse.logica.autenticacion.CredencialesInvalidasException;
import uy.carga.tse.logica.autenticacion.Identidad;
import uy.carga.tse.logica.autenticacion.RolRevocadoException;
import uy.carga.tse.logica.autenticacion.ServicioJwt;
import uy.carga.tse.servicios.JaxRsFalso;
import uy.carga.tse.servicios.seguridad.CookieSesion;
import uy.carga.tse.servicios.seguridad.MecanismoJwt;

class AutenticacionResourceTest {

    private static final Instant VENCE = Instant.now().plus(
        Duration.ofHours(8)
    );

    private final AutenticacionResource recurso = new AutenticacionResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.autenticacionServicio = mock(AutenticacionServicioLocal.class);
        recurso.servicioJwt = mock(ServicioJwt.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private static DetalleSesionDto sesion(String token) {
        return new DetalleSesionDto(
            token,
            token == null ? null : "Bearer",
            VENCE,
            "ADMINISTRADOR",
            "12345678",
            "Ana",
            "Perez"
        );
    }

    @Test
    void elLoginDejaElTokenEnLaCookieYNoEnElCuerpo() {
        IniciarSesionDto dto = new IniciarSesionDto(
            "12345678",
            "clave",
            "ADMINISTRADOR"
        );
        when(recurso.autenticacionServicio.iniciarSesion(dto)).thenReturn(
            sesion("jwt")
        );

        Response r = recurso.iniciarSesion(dto);

        assertEquals(200, r.getStatus());
        assertEquals(sesion(null), r.getEntity());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
        NewCookie cookie = r.getCookies().get(CookieSesion.NOMBRE);
        assertEquals("jwt", cookie.getValue());
        assertEquals("/api", cookie.getPath());
    }

    @Test
    void conCredencialesInvalidasNoSeEmiteCookie() {
        IniciarSesionDto dto = new IniciarSesionDto("1", "mala", "CHOFER");
        when(recurso.autenticacionServicio.iniciarSesion(dto)).thenThrow(
            new CredencialesInvalidasException()
        );

        assertThrows(CredencialesInvalidasException.class, () ->
            recurso.iniciarSesion(dto)
        );
    }

    @Test
    void meDevuelveLosDatosDeLaSesionDelTokenSinElToken() {
        UUID usuario = UUID.randomUUID();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(MecanismoJwt.ATRIBUTO_TOKEN)).thenReturn(
            "jwt"
        );
        when(recurso.servicioJwt.verificar("jwt")).thenReturn(
            new Identidad(usuario, Rol.ADMINISTRADOR)
        );
        when(recurso.servicioJwt.vencimiento("jwt")).thenReturn(VENCE);
        when(
            recurso.autenticacionServicio.detalleSesion(
                usuario,
                Rol.ADMINISTRADOR,
                VENCE
            )
        ).thenReturn(sesion("otro"));

        Response r = recurso.sesionActual(request);

        assertEquals(200, r.getStatus());
        DetalleSesionDto cuerpo = (DetalleSesionDto) r.getEntity();
        assertNull(cuerpo.token());
        assertNull(cuerpo.tipo());
        assertEquals(VENCE, cuerpo.expiraEn());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
    }

    @Test
    void meConUnRolRevocadoPropagaLaExcepcion() {
        UUID usuario = UUID.randomUUID();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(MecanismoJwt.ATRIBUTO_TOKEN)).thenReturn(
            "jwt"
        );
        when(recurso.servicioJwt.verificar("jwt")).thenReturn(
            new Identidad(usuario, Rol.CHOFER)
        );
        when(recurso.servicioJwt.vencimiento("jwt")).thenReturn(VENCE);
        when(
            recurso.autenticacionServicio.detalleSesion(
                usuario,
                Rol.CHOFER,
                VENCE
            )
        ).thenThrow(new RolRevocadoException(usuario, Rol.CHOFER));

        assertThrows(RolRevocadoException.class, () ->
            recurso.sesionActual(request)
        );
    }

    @Test
    void elLogoutBorraLaCookieY204() {
        Response r = recurso.cerrarSesion();

        assertEquals(204, r.getStatus());
        NewCookie cookie = r.getCookies().get(CookieSesion.NOMBRE);
        assertEquals("", cookie.getValue());
        assertEquals(0, cookie.getMaxAge());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
        verifyNoInteractions(recurso.autenticacionServicio);
    }
}
