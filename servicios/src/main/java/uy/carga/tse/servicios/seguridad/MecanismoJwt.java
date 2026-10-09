package uy.carga.tse.servicios.seguridad;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.authentication.mechanism.http.HttpAuthenticationMechanism;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.security.enterprise.identitystore.CredentialValidationResult;
import jakarta.security.enterprise.identitystore.IdentityStoreHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Autentica cada request con el JWT del header {@code Authorization: Bearer}.
 * No hay sesion HTTP: el mecanismo corre en todas las requests. Sin header o
 * con un token invalido la request sigue como anonima: los recursos con
 * {@code @RolesAllowed} la rechazan con 401 (ver ForbiddenMapper).
 */
@ApplicationScoped
public class MecanismoJwt implements HttpAuthenticationMechanism {

    private static final String ESQUEMA = "Bearer ";

    @Inject
    IdentityStoreHandler identityStoreHandler;

    @Override
    public AuthenticationStatus validateRequest(
        HttpServletRequest request,
        HttpServletResponse response,
        HttpMessageContext contexto
    ) {
        String header = request.getHeader("Authorization");
        if (
            header == null ||
            !header.regionMatches(true, 0, ESQUEMA, 0, ESQUEMA.length())
        ) {
            return contexto.doNothing();
        }
        CredentialValidationResult resultado = identityStoreHandler.validate(
            new CredencialJwt(header.substring(ESQUEMA.length()).trim())
        );
        if (resultado.getStatus() != CredentialValidationResult.Status.VALID) {
            return contexto.doNothing();
        }
        return contexto.notifyContainerAboutLogin(resultado);
    }
}
