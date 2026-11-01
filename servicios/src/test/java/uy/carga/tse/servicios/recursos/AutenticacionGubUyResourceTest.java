package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.CanjearTicketDto;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.RolInvalidoException;
import uy.carga.tse.logica.autenticacion.RolNoAsignadoException;
import uy.carga.tse.logica.autenticacion.Sesion;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyAuthException;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyConfig;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyIdentity;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyLoginService;
import uy.carga.tse.logica.autenticacion.gubuy.SesionEmisorJwt;
import uy.carga.tse.logica.autenticacion.gubuy.TicketMovilServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;
import uy.carga.tse.servicios.seguridad.CookieSesion;

class AutenticacionGubUyResourceTest {

    private static final String WEB = "https://backoffice.carga.uy/login";
    private static final String MOVIL = "cargauy://login";
    private static final String FLUJO = "flujo-firmado";
    private static final GubUyIdentity IDENTIDAD = new GubUyIdentity(
        "sub",
        "12345678",
        "ana@correo.uy",
        "verificado"
    );

    private final AutenticacionGubUyResource recurso =
        new AutenticacionGubUyResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.login = mock(GubUyLoginService.class);
        recurso.sesiones = mock(SesionEmisorJwt.class);
        recurso.config = mock(GubUyConfig.class);
        recurso.tickets = mock(TicketMovilServicioLocal.class);
        when(recurso.config.cookieSecure()).thenReturn(true);
        when(recurso.login.returnToFrom(FLUJO)).thenReturn(Optional.of(WEB));
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private void completaCon(String returnTo, String rol, String challenge) {
        when(recurso.login.complete("code", "state", FLUJO)).thenReturn(
            new GubUyLoginService.LoginResult(
                IDENTIDAD,
                returnTo,
                rol,
                challenge
            )
        );
    }

    private static void esLaCookieDeFlujoBorrada(Response r) {
        NewCookie flujo = r
            .getCookies()
            .get(AutenticacionGubUyResource.COOKIE_FLUJO);
        assertEquals("", flujo.getValue());
        assertEquals(0, flujo.getMaxAge());
        assertEquals("/", flujo.getPath());
    }

    // ---- login ----

    @Test
    void iniciarRedirigeAGubUyConLaCookieDeFlujo() {
        URI autorizacion = URI.create("https://auth.gub.uy/authorize?x=1");
        when(recurso.login.start(WEB, "FUNCIONARIO", null)).thenReturn(
            new GubUyLoginService.LoginStart(
                autorizacion,
                FLUJO,
                Duration.ofMinutes(10)
            )
        );

        Response r = recurso.iniciar(WEB, "FUNCIONARIO", null);

        assertEquals(303, r.getStatus());
        assertEquals(autorizacion, r.getLocation());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
        NewCookie flujo = r
            .getCookies()
            .get(AutenticacionGubUyResource.COOKIE_FLUJO);
        assertEquals(FLUJO, flujo.getValue());
        assertEquals(600, flujo.getMaxAge());
        assertEquals("/", flujo.getPath());
        assertTrue(flujo.isHttpOnly());
        assertTrue(flujo.isSecure());
        assertEquals(NewCookie.SameSite.LAX, flujo.getSameSite());
    }

    @Test
    void laCookieDeFlujoNoEsSecureSiSeDesactivaEnLaConfiguracion() {
        when(recurso.config.cookieSecure()).thenReturn(false);
        when(recurso.login.start(MOVIL, "chofer", "c")).thenReturn(
            new GubUyLoginService.LoginStart(
                URI.create("https://auth.gub.uy/authorize"),
                FLUJO,
                Duration.ofMinutes(5)
            )
        );

        Response r = recurso.iniciar(MOVIL, "chofer", "c");

        assertFalse(
            r
                .getCookies()
                .get(AutenticacionGubUyResource.COOKIE_FLUJO)
                .isSecure()
        );
    }

    @Test
    void iniciarConUnRolInvalidoFallaAntesDeIrAGubUy() {
        assertThrows(RolInvalidoException.class, () ->
            recurso.iniciar(WEB, "SUPERUSUARIO", null)
        );
        verifyNoInteractions(recurso.login);
    }

    // ---- callback: error informado por gub.uy ----

    @Test
    void siElUsuarioCanceloVuelveAlFrontConGubUyCancelado() {
        Response r = recurso.callback(null, null, "access_denied", FLUJO);

        assertEquals(303, r.getStatus());
        assertEquals(
            URI.create(WEB + "#error=GUBUY_CANCELADO"),
            r.getLocation()
        );
        esLaCookieDeFlujoBorrada(r);
        verify(recurso.login, never()).complete(any(), any(), any());
    }

    @Test
    void otroErrorDeGubUyVuelveConGubUyError() {
        Response r = recurso.callback(null, null, "server_error", FLUJO);

        assertEquals(URI.create(WEB + "#error=GUBUY_ERROR"), r.getLocation());
    }

    @Test
    void conErrorYSinCookieDeFlujoValidaSePropagaLaExcepcion() {
        when(recurso.login.returnToFrom("vencida")).thenReturn(
            Optional.empty()
        );

        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            recurso.callback(null, null, "access_denied", "vencida")
        );
        assertEquals(CodigoError.GUBUY_CANCELADO, e.codigo());
    }

    // ---- callback: login completo ----

    @Test
    void aUnFrontWebLeDejaLaSesionEnLaCookieYNoEnLaUrl() {
        completaCon(WEB, "FUNCIONARIO", null);
        Instant vence = Instant.now().plus(Duration.ofHours(1));
        when(
            recurso.sesiones.emitirSesion(IDENTIDAD, Rol.FUNCIONARIO)
        ).thenReturn(new Sesion("jwt", vence, Rol.FUNCIONARIO));

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(303, r.getStatus());
        assertEquals(URI.create(WEB), r.getLocation());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
        esLaCookieDeFlujoBorrada(r);
        NewCookie sesion = r.getCookies().get(CookieSesion.NOMBRE);
        assertEquals("jwt", sesion.getValue());
        assertTrue(sesion.isHttpOnly());
        verifyNoInteractions(recurso.tickets);
    }

    @Test
    void aLaAppMovilLeMandaUnTicketCodificadoYNoElToken() {
        completaCon(MOVIL, "CHOFER", "challenge");
        UUID usuario = UUID.randomUUID();
        when(recurso.sesiones.resolver(IDENTIDAD, Rol.CHOFER)).thenReturn(
            new SesionEmisorJwt.CuentaActiva(usuario, Rol.CHOFER)
        );
        when(
            recurso.tickets.emitir(usuario, Rol.CHOFER, "challenge")
        ).thenReturn("a+b/c=");

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(
            URI.create(MOVIL + "#ticket=a%2Bb%2Fc%3D"),
            r.getLocation()
        );
        esLaCookieDeFlujoBorrada(r);
        assertFalse(r.getCookies().containsKey(CookieSesion.NOMBRE));
        verify(recurso.sesiones, never()).emitirSesion(any(), any());
    }

    @Test
    void sinRolPedidoSeResuelveConRolNulo() {
        completaCon(MOVIL, null, "challenge");
        UUID usuario = UUID.randomUUID();
        when(recurso.sesiones.resolver(IDENTIDAD, null)).thenReturn(
            new SesionEmisorJwt.CuentaActiva(usuario, Rol.CHOFER)
        );
        when(
            recurso.tickets.emitir(usuario, Rol.CHOFER, "challenge")
        ).thenReturn("t");

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(URI.create(MOVIL + "#ticket=t"), r.getLocation());
    }

    @Test
    void siFallaElCanjeDelCodigoVuelveAlFrontConElMotivo() {
        when(recurso.login.complete("code", "state", FLUJO)).thenThrow(
            new GubUyAuthException(
                CodigoError.GUBUY_ESTADO_INVALIDO,
                "state no coincide"
            )
        );

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(
            URI.create(WEB + "#error=GUBUY_ESTADO_INVALIDO"),
            r.getLocation()
        );
        esLaCookieDeFlujoBorrada(r);
        assertFalse(r.getCookies().containsKey(CookieSesion.NOMBRE));
    }

    @Test
    void siElUsuarioNoTieneElRolVuelveAlFrontConRolNoAsignado() {
        completaCon(WEB, "AUTORIDAD", null);
        when(recurso.sesiones.emitirSesion(IDENTIDAD, Rol.AUTORIDAD)).thenThrow(
            new RolNoAsignadoException(Rol.AUTORIDAD)
        );

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(
            URI.create(WEB + "#error=ROL_NO_ASIGNADO"),
            r.getLocation()
        );
    }

    @Test
    void unRolInvalidoGuardadoEnElFlujoVuelveConRolInvalido() {
        completaCon(WEB, "OTRO", null);

        Response r = recurso.callback("code", "state", null, FLUJO);

        assertEquals(URI.create(WEB + "#error=ROL_INVALIDO"), r.getLocation());
        verifyNoInteractions(recurso.sesiones);
    }

    @Test
    void siFallaElCallbackYLaCookieDeFlujoNoEsValidaSePropaga() {
        GubUyAuthException causa = new GubUyAuthException(
            CodigoError.GUBUY_ESTADO_INVALIDO,
            "x"
        );
        when(recurso.login.complete("code", "state", null)).thenThrow(causa);
        when(recurso.login.returnToFrom(null)).thenReturn(Optional.empty());

        assertSame(
            causa,
            assertThrows(GubUyAuthException.class, () ->
                recurso.callback("code", "state", null, null)
            )
        );
    }

    // ---- canje ----

    @Test
    void canjearDevuelveLaSesionSinCache() {
        DetalleSesionDto sesion = new DetalleSesionDto(
            "jwt",
            "Bearer",
            Instant.now(),
            "CHOFER",
            "12345678",
            "Ana",
            "Perez"
        );
        when(recurso.tickets.canjear("ticket", "verifier")).thenReturn(sesion);

        Response r = recurso.canjear(
            new CanjearTicketDto("ticket", "verifier")
        );

        assertEquals(200, r.getStatus());
        assertSame(sesion, r.getEntity());
        assertEquals("no-store", r.getHeaderString("Cache-Control"));
    }
}
