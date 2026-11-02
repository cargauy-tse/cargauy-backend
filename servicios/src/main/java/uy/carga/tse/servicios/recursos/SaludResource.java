package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.Map;
import uy.carga.tse.datatypes.metricas.SaludDto;
import uy.carga.tse.logica.metricas.SaludServicioLocal;

/**
 * Health checks para la plataforma o el balanceador. Son publicos: no
 * devuelven datos sensibles, solo el estado de cada dependencia.
 * <ul>
 *   <li>{@code /health/live}: la aplicacion esta desplegada y responde. No
 *       mira dependencias, para que una base caida no haga reiniciar el
 *       contenedor.</li>
 *   <li>{@code /health/ready}: Postgres, Mongo y Kafka responden; 503 si
 *       alguna no.</li>
 * </ul>
 */
@Path("/health")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class SaludResource {

    @Inject
    SaludServicioLocal saludServicio;

    @GET
    @Path("/live")
    public SaludDto live() {
        return new SaludDto(SaludDto.UP, Map.of());
    }

    @GET
    @Path("/ready")
    public Response ready() {
        SaludDto salud = saludServicio.verificar();
        return Response.status(
            salud.arriba()
                ? Response.Status.OK
                : Response.Status.SERVICE_UNAVAILABLE
        )
            .entity(salud)
            .build();
    }
}
