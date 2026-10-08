package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.excepciones.ConflictoException;

@Provider
public class ConflictoMapper implements ExceptionMapper<ConflictoException> {

    @Override
    public Response toResponse(ConflictoException e) {
        return Response.status(Status.CONFLICT)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(Status.CONFLICT.getStatusCode(), e.getMessage())
            )
            .build();
    }
}
