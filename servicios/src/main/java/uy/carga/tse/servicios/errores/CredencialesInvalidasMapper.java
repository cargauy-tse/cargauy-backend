package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;

@Provider
public class CredencialesInvalidasMapper
    implements ExceptionMapper<CredencialesInvalidasException>
{

    @Override
    public Response toResponse(CredencialesInvalidasException e) {
        return Response.status(Status.UNAUTHORIZED)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(
                    Status.UNAUTHORIZED.getStatusCode(),
                    e.getMessage()
                )
            )
            .build();
    }
}
