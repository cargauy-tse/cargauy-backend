package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;

@Provider
public class RecursoNoEncontradoMapper
    implements ExceptionMapper<RecursoNoEncontradoException>
{

    @Override
    public Response toResponse(RecursoNoEncontradoException e) {
        return Response.status(Status.NOT_FOUND)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(Status.NOT_FOUND.getStatusCode(), e.getMessage())
            )
            .build();
    }
}
