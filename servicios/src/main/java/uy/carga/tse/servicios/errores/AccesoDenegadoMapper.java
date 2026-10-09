package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.excepciones.AccesoDenegadoException;

@Provider
public class AccesoDenegadoMapper
    implements ExceptionMapper<AccesoDenegadoException>
{

    @Override
    public Response toResponse(AccesoDenegadoException e) {
        return AccesoDenegadoMapper.prohibido(e.getMessage());
    }

    static Response prohibido(String mensaje) {
        return Response.status(Status.FORBIDDEN)
            .type(MediaType.APPLICATION_JSON)
            .entity(new ErrorDto(Status.FORBIDDEN.getStatusCode(), mensaje))
            .build();
    }
}
