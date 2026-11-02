package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import uy.carga.tse.datatypes.metricas.MetricasDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.metricas.MetricasServicioLocal;

/**
 * Metricas de funcionamiento: las de la instancia de la logica que atiende la
 * request y las que publica cada instancia de ingesta en Mongo.
 */
@RolesAllowed(Roles.ADMINISTRADOR)
@Path("/admin/metricas")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class MetricasResource {

    @Inject
    MetricasServicioLocal metricasServicio;

    @GET
    public MetricasDto obtener() {
        return metricasServicio.obtener();
    }
}
