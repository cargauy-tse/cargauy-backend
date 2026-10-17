package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.CanjearTicketDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.RolesUsuario;
import uy.carga.tse.logica.autenticacion.Sesion;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyAuthException;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyConfig;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyLoginService;
import uy.carga.tse.logica.autenticacion.gubuy.SesionEmisorJwt;
import uy.carga.tse.logica.autenticacion.gubuy.TicketMovilServicioLocal;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.servicios.seguridad.CookieSesion;

/**
 * Login con gub.uy (ID Uruguay, OpenID Connect). Endpoints publicos: no llevan
 * {@code @RolesAllowed}. La redirect_uri que se registra en AGESIC es la raiz
 * del servidor ({@code https://<host>/}): un filtro de Undertow
 * (configuracion.cli) reescribe {@code GET /?code=...} a este callback, que
 * sigue en {@code /api/auth/gubuy/callback} dentro de la aplicacion.
 * <ul>
 *   <li>GET /auth/gubuy/login?returnTo=...&amp;rol=CHOFER redirige a ID Uruguay;
 *       "rol" es el rol con el que se quiere entrar (CHOFER desde el movil,
 *       ENCARGADO_EMPRESA o FUNCIONARIO desde la web)</li>
 *   <li>GET /auth/gubuy/callback vuelve de ID Uruguay</li>
 *   <li>POST /auth/gubuy/canje canjea el ticket de la app movil por el JWT</li>
 * </ul>
 * Al terminar redirige a returnTo, o con {@code #error=<CodigoError>} si no se
 * pudo iniciar sesion. Si returnTo es una pagina web (http/https) la sesion
 * queda en la cookie httpOnly {@link CookieSesion} y el token no pasa por la URL
 * ni por el JavaScript del front, que consulta GET /auth/me.
 * <p>
 * Si es el deep link de la app movil, el JWT no va en la URL: otra app podria
 * registrar el mismo esquema y recibirlo. La app inicia el login con
 * {@code challenge=base64url(SHA-256(verifier))}, el callback redirige con un
 * ticket de un solo uso ({@code #ticket=...}, vence en un minuto) y la app lo
 * canjea con POST /auth/gubuy/canje enviando el verifier, que nunca salio de
 * ella.
 */
@Path("/auth/gubuy")
@RequestScoped
public class AutenticacionGubUyResource {

    private static final Logger log = LoggerFactory.getLogger(
        AutenticacionGubUyResource.class
    );

    static final String COOKIE_FLUJO = "gubuy_flow";
    // la cookie de flujo vuelve en el callback, que gub.uy invoca en la raiz (/)
    private static final String RUTA_COOKIE = "/";

    @Inject
    GubUyLoginService login;

    @Inject
    SesionEmisorJwt sesiones;

    @Inject
    GubUyConfig config;

    @Inject
    TicketMovilServicioLocal tickets;

    @GET
    @Path("/login")
    public Response iniciar(
        @QueryParam("returnTo") String returnTo,
        @QueryParam("rol") String rol,
        @QueryParam("challenge") String challenge
    ) {
        RolesUsuario.parsear(rol); // falla antes de mandar al usuario a gub.uy
        GubUyLoginService.LoginStart inicio = login.start(
            returnTo,
            rol,
            challenge
        );
        return Response.seeOther(inicio.authorizationUri())
            .cookie(
                cookieFlujo(
                    inicio.flowToken(),
                    (int) inicio.flowTtl().toSeconds()
                )
            )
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
            CodigoError codigo = "access_denied".equals(error)
                ? CodigoError.GUBUY_CANCELADO
                : CodigoError.GUBUY_ERROR;
            return volverConError(
                flujo,
                borrar,
                new GubUyAuthException(codigo, "gub.uy informo un error")
            );
        }
        try {
            GubUyLoginService.LoginResult resultado = login.complete(
                code,
                state,
                flujo
            );
            Rol rol = RolesUsuario.parsear(resultado.rol());
            if (GubUyLoginService.esDestinoWeb(resultado.returnTo())) {
                Sesion sesion = sesiones.emitirSesion(
                    resultado.identity(),
                    rol
                );
                return redirigir(
                    resultado.returnTo(),
                    borrar,
                    CookieSesion.emitir(sesion.token(), sesion.expiraEn())
                );
            }
            SesionEmisorJwt.CuentaActiva cuenta = sesiones.resolver(
                resultado.identity(),
                rol
            );
            String ticket = tickets.emitir(
                cuenta.usuarioId(),
                cuenta.rol(),
                resultado.challenge()
            );
            return redirigir(
                resultado.returnTo() + "#ticket=" + codificar(ticket),
                borrar
            );
        } catch (ExcepcionNegocio e) {
            return volverConError(flujo, borrar, e);
        }
    }

    /**
     * La app movil canjea el ticket del deep link por el JWT, que recibe en el
     * cuerpo junto con los datos de la sesion. Publico: el ticket y el verifier
     * son la credencial.
     */
    @POST
    @Path("/canje")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response canjear(@Valid CanjearTicketDto dto) {
        return Response.ok(tickets.canjear(dto.ticket(), dto.verifier()))
            .header("Cache-Control", "no-store")
            .build();
    }

    /**
     * Vuelve al frontend con el motivo, para que muestre un mensaje en lugar de
     * un JSON en pantalla. Si la cookie de flujo no es valida no se sabe a donde
     * volver y se propaga la excepcion (la traducen los mappers).
     */
    private Response volverConError(
        String flujo,
        NewCookie borrar,
        ExcepcionNegocio causa
    ) {
        // sin esto un fallo del flujo no deja rastro en el servidor (el usuario solo ve #error=...)
        log.warn(
            "Login con gub.uy no completado: codigo={} detalle={}",
            causa.codigo(),
            causa.getMessage()
        );
        return login
            .returnToFrom(flujo)
            .map(returnTo ->
                redirigir(returnTo + "#error=" + causa.codigo().name(), borrar)
            )
            .orElseThrow(() -> causa);
    }

    private static Response redirigir(String destino, NewCookie... cookies) {
        return Response.seeOther(URI.create(destino))
            .cookie(cookies)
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
