package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.seguridad.gubuy.GubUyAuthException;

/**
 * Errores del login con gub.uy que no se pueden devolver al frontend por
 * redireccion (falta o es invalida la cookie de flujo, pedido mal formado).
 */
@Provider
public class GubUyAuthMapper implements ExceptionMapper<GubUyAuthException> {

    private static final Logger log = LoggerFactory.getLogger(
        GubUyAuthMapper.class
    );

    @Override
    public Response toResponse(GubUyAuthException e) {
        log.warn("Login con gub.uy rechazado: {}", e.code());
        Status estado = switch (e.code()) {
            case "invalid_request" -> Status.BAD_REQUEST;
            case "email_en_uso" -> Status.CONFLICT;
            case "sin_rol",
                "rol_no_permitido",
                "rol_requerido",
                "menor_de_edad",
                "persona_no_encontrada",
                "email_requerido" -> Status.FORBIDDEN;
            default -> Status.UNAUTHORIZED;
        };
        return Response.status(estado)
            .type(MediaType.APPLICATION_JSON)
            .entity(new ErrorDto(estado.getStatusCode(), e.getMessage()))
            .build();
    }
}
