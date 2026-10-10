package uy.carga.tse.servicios.errores;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.logica.seguridad.gubuy.GubUyUnavailableException;

/**
 * gub.uy (o la PDI) no responde: el login con gub.uy queda degradado pero el
 * resto de la plataforma sigue funcionando (AC10).
 */
@Provider
public class GubUyNoDisponibleMapper
    implements ExceptionMapper<GubUyUnavailableException>
{

    private static final Logger log = LoggerFactory.getLogger(
        GubUyNoDisponibleMapper.class
    );

    @Override
    public Response toResponse(GubUyUnavailableException e) {
        log.warn("gub.uy no disponible: {}", e.getMessage());
        return Response.status(Status.SERVICE_UNAVAILABLE)
            .type(MediaType.APPLICATION_JSON)
            .entity(
                new ErrorDto(
                    Status.SERVICE_UNAVAILABLE.getStatusCode(),
                    "El inicio de sesion con gub.uy no esta disponible en este momento"
                )
            )
            .build();
    }
}
