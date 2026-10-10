package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.seguridad.gubuy.GubUyAuthException;
import uy.carga.tse.logica.seguridad.gubuy.GubUyConfig;
import uy.carga.tse.logica.seguridad.gubuy.GubUyLoginService;
import uy.carga.tse.logica.seguridad.gubuy.GubUyUnavailableException;
import uy.carga.tse.logica.seguridad.gubuy.SesionEmisor;

/**
 * Login con gub.uy (ID Uruguay, OpenID Connect). Endpoints publicos: no llevan
 * {@code @RolesAllowed}. Con el context-root /api, la redirect_uri que se
 * registra en AGESIC es {@code https://<host>/api/auth/gubuy/callback}.
 * <ul>
 *   <li>GET /auth/gubuy/login?returnTo=...&amp;rol=CHOFER redirige a ID Uruguay;
 *       "rol" es el rol con el que se quiere entrar (CHOFER desde el movil,
 *       ENCARGADO_EMPRESA o FUNCIONARIO desde la web)</li>
 *   <li>GET /auth/gubuy/callback vuelve de ID Uruguay</li>
 * </ul>
 * Al terminar redirige a returnTo con el JWT de la plataforma en el fragmento
 * ({@code #token=...}), que no se envia a servidores ni queda en logs de
 * acceso, o con {@code #error=<codigo>} si no se pudo iniciar sesion.
 */
@Path("/auth/gubuy")
@RequestScoped
public class AutenticacionGubUyResource {

    private static final Logger log = LoggerFactory.getLogger(
        AutenticacionGubUyResource.class
    );

    static final String COOKIE_FLUJO = "gubuy_flow";
    private static final String RUTA_COOKIE = "/api/auth/gubuy";

    @Inject
    GubUyLoginService login;

    @Inject
    SesionEmisor sesiones;

    @Inject
    GubUyConfig config;

    @GET
    @Path("/login")
    public Response iniciar(
        @QueryParam("returnTo") String returnTo,
        @QueryParam("rol") String rol
    ) {
        parsearRol(rol); // falla antes de mandar al usuario a gub.uy
        GubUyLoginService.LoginStart inicio = login.start(returnTo, rol);
        return Response.seeOther(inicio.authorizationUri())
            .cookie(cookieFlujo(inicio.flowToken(), (int) inicio.flowTtl().toSeconds()))
            .header("Cache-Control", "no-store")
            .build();
    }

    @GET
    @Path("/callback")
    public Response callback(
        @QueryParam("code") String code,
        @QueryParam("state") String state,
        @QueryParam("error") String error,
        @CookieParam(COOKIE_FLUJO) String flujo
    ) {
        NewCookie borrar = cookieFlujo("", 0); // la cookie de flujo es de un solo uso

        if (error != null) {
            // gub.uy informo un error (p. ej. el usuario cancelo)
            String codigo = "access_denied".equals(error) ? error : "authentication_failed";
            return volverConError(
                flujo,
                codigo,
                borrar,
                new GubUyAuthException(codigo, "No se pudo iniciar sesion con gub.uy")
            );
        }
        try {
            GubUyLoginService.LoginResult resultado = login.complete(code, state, flujo);
            String token = sesiones.emitirToken(
                resultado.identity(),
                parsearRol(resultado.rol())
            );
            return redirigir(
                resultado.returnTo() + "#token=" + codificar(token),
                borrar
            );
        } catch (GubUyAuthException e) {
            return volverConError(flujo, e.code(), borrar, e);
        } catch (GubUyUnavailableException e) {
            return volverConError(flujo, "gubuy_unavailable", borrar, e);
        }
    }

    /**
     * Vuelve al frontend con el motivo, para que muestre un mensaje en lugar de
     * un JSON en pantalla. Si la cookie de flujo no es valida no se sabe a donde
     * volver y se propaga la excepcion (la traducen los mappers).
     */
    private Response volverConError(
        String flujo,
        String codigo,
        NewCookie borrar,
        RuntimeException causa
    ) {
        // sin esto un fallo del flujo no deja rastro en el servidor (el usuario solo ve #error=...)
        log.warn(
            "Login con gub.uy no completado: codigo={} detalle={}",
            codigo,
            causa.getMessage()
        );
        return login
            .returnToFrom(flujo)
            .map(returnTo -> redirigir(returnTo + "#error=" + codificar(codigo), borrar))
            .orElseThrow(() -> causa);
    }

    private static Rol parsearRol(String rol) {
        if (rol == null || rol.isBlank()) {
            return null;
        }
        try {
            return Rol.valueOf(rol.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new GubUyAuthException("invalid_request", "Rol desconocido");
        }
    }

    private static Response redirigir(String destino, NewCookie borrar) {
        return Response.seeOther(URI.create(destino))
            .cookie(borrar)
            .header("Cache-Control", "no-store")
            .build();
    }

    private NewCookie cookieFlujo(String valor, int maxAgeSegundos) {
        return new NewCookie.Builder(COOKIE_FLUJO)
            .value(valor)
            .path(RUTA_COOKIE)
            .maxAge(maxAgeSegundos)
            .httpOnly(true)
            .secure(config.cookieSecure())
            // el callback es una navegacion top-level GET desde gub.uy
            .sameSite(NewCookie.SameSite.LAX)
            .build();
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }
}