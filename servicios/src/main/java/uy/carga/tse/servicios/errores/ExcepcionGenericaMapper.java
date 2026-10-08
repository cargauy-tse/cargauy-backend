package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.ErrorDto;

@Provider
public class ExcepcionGenericaMapper implements ExceptionMapper<Exception> {

    private static final Logger log = LoggerFactory.getLogger(
        ExcepcionGenericaMapper.class
    );

    @Override
    public Response toResponse(Exception e) {
        if (
            e instanceof WebApplicationException web &&
            web.getResponse().getStatus() < 500
        ) {
            int estado = web.getResponse().getStatus();
            return Response.status(estado)
                .type(MediaType.APPLICATION_JSON)
                .entity(new ErrorDto(estado, web.getMessage()))
                .build();
        }
        log.error("Error no controlado", e);
        return Response.status(Status.INTERNAL_SERVER_ERROR)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(
                    Status.INTERNAL_SERVER_ERROR.getStatusCode(),
                    "Error interno del servidor"
                )
            )
            .build();
    }
}
