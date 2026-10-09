package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.excepciones.ValidacionNegocioException;

@Provider
public class ValidacionNegocioMapper
    implements ExceptionMapper<ValidacionNegocioException> {

    @Override
    public Response toResponse(ValidacionNegocioException e) {
        return Response.status(Status.BAD_REQUEST)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(
                    Status.BAD_REQUEST.getStatusCode(),
                    e.getMessage()
                )
            )
            .build();
    }
}
