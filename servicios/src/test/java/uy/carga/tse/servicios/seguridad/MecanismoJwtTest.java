package uy.carga.tse.servicios.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.security.enterprise.credential.Credential;
import jakarta.security.enterprise.identitystore.CredentialValidationResult;
import jakarta.security.enterprise.identitystore.IdentityStoreHandler;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MecanismoJwtTest {

    private static final CredentialValidationResult VALIDO =
        new CredentialValidationResult("usuario", Set.of("CHOFER"));

    private final MecanismoJwt mecanismo = new MecanismoJwt();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(
        HttpServletResponse.class
    );
    private final HttpMessageContext contexto = mock(HttpMessageContext.class);

    @BeforeEach
    void preparar() {
        mecanismo.identityStoreHandler = mock(IdentityStoreHandler.class);
        when(contexto.doNothing()).thenReturn(AuthenticationStatus.NOT_DONE);
        when(
            contexto.notifyContainerAboutLogin(
                any(CredentialValidationResult.class)
            )
        ).thenReturn(AuthenticationStatus.SUCCESS);
    }

    private String tokenValidado() {
        ArgumentCaptor<Credential> credencial = ArgumentCaptor.forClass(
            Credential.class
        );
        verify(mecanismo.identityStoreHandler).validate(credencial.capture());
        return ((CredencialJwt) credencial.getValue()).token();
    }

    @Test
    void tomaElTokenDelHeaderBearer() {
        assertEquals("abc", MecanismoJwt.extraerToken("Bearer abc", null));
        assertEquals("abc", MecanismoJwt.extraerToken("bearer  abc ", null));
    }

    @Test
    void sinHeaderTomaLaCookie() {
        assertEquals("abc", MecanismoJwt.extraerToken(null, "abc"));
    }

    @Test
    void conHeaderLaCookieSeIgnora() {
        assertEquals(
            "del-header",
            MecanismoJwt.extraerToken("Bearer del-header", "de-la-cookie")
        );
        // un Authorization que no es Bearer deja la request anonima
        assertNull(MecanismoJwt.extraerToken("Basic dXNlcjpwYXNz", "abc"));
    }

    @Test
    void sinHeaderNiCookieNoHayToken() {
        assertNull(MecanismoJwt.extraerToken(null, null));
        assertNull(MecanismoJwt.extraerToken(null, " "));
    }

    @Test
    void unEsquemaQueSoloEmpiezaConBearerNoEsBearer() {
        assertNull(MecanismoJwt.extraerToken("Bearerabc", null));
    }

    @Test
    void sinTokenSigueComoAnonimoSinValidar() {
        assertEquals(
            AuthenticationStatus.NOT_DONE,
            mecanismo.validateRequest(request, response, contexto)
        );

        verifyNoInteractions(mecanismo.identityStoreHandler);
        verify(contexto, never()).notifyContainerAboutLogin(
            any(CredentialValidationResult.class)
        );
    }

    @Test
    void conUnTokenValidoAutenticaYGuardaElToken() {
        when(request.getHeader("Authorization")).thenReturn("Bearer abc");
        when(mecanismo.identityStoreHandler.validate(any())).thenReturn(VALIDO);

        assertEquals(
            AuthenticationStatus.SUCCESS,
            mecanismo.validateRequest(request, response, contexto)
        );

        assertEquals("abc", tokenValidado());
        verify(request).setAttribute(MecanismoJwt.ATRIBUTO_TOKEN, "abc");
        verify(contexto).notifyContainerAboutLogin(VALIDO);
    }

    @Test
    void conUnTokenInvalidoSigueComoAnonimo() {
        when(request.getHeader("Authorization")).thenReturn("Bearer abc");
        when(mecanismo.identityStoreHandler.validate(any())).thenReturn(
            CredentialValidationResult.INVALID_RESULT
        );

        assertEquals(
            AuthenticationStatus.NOT_DONE,
            mecanismo.validateRequest(request, response, contexto)
        );

        verify(request, never()).setAttribute(anyString(), any());
        verify(contexto, never()).notifyContainerAboutLogin(
            any(CredentialValidationResult.class)
        );
    }

    @Test
    void tomaElTokenDeLaCookieDeSesionEntreOtrasCookies() {
        when(request.getCookies()).thenReturn(new Cookie[] {
            new Cookie("otra", "x"),
            new Cookie(CookieSesion.NOMBRE, "de-la-cookie"),
        });
        when(mecanismo.identityStoreHandler.validate(any())).thenReturn(VALIDO);

        mecanismo.validateRequest(request, response, contexto);

        assertEquals("de-la-cookie", tokenValidado());
    }

    @Test
    void conOtrasCookiesYSinLaDeSesionEsAnonimo() {
        when(request.getCookies()).thenReturn(new Cookie[] {
            new Cookie("otra", "x"),
        });

        mecanismo.validateRequest(request, response, contexto);

        verifyNoInteractions(mecanismo.identityStoreHandler);
    }

    @Test
    void conHeaderYCookieValidaElDelHeader() {
        when(request.getHeader("Authorization")).thenReturn("Bearer header");
        when(request.getCookies()).thenReturn(new Cookie[] {
            new Cookie(CookieSesion.NOMBRE, "cookie"),
        });
        when(mecanismo.identityStoreHandler.validate(any())).thenReturn(VALIDO);

        mecanismo.validateRequest(request, response, contexto);

        assertEquals("header", tokenValidado());
    }
}
