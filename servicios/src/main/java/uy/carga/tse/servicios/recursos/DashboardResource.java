package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltroDashboardParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.dashboard.DashboardServicioLocal;
import uy.carga.tse.logica.dashboard.DashboardServicioLocal.ArchivoCsv;

/**
 * Dashboard de autoridades (CU 31 y 32). Filtros: desde, hasta, tipoCarga
 * (repetible) y zona (latitud, longitud, radioKm). La exportacion a PDF la
 * arma el backoffice con los mismos datos.
 */
@RolesAllowed(Roles.AUTORIDAD)
@Path("/dashboard")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {

    static final String TEXT_CSV = "text/csv; charset=UTF-8";

    @Inject
    DashboardServicioLocal dashboardServicio;

    @GET
    public DashboardDto obtener(@BeanParam FiltroDashboardParams filtro) {
        return dashboardServicio.obtener(filtro);
    }

    @GET
    @Path("/csv")
    @Produces(TEXT_CSV)
    public Response exportarCsv(@BeanParam FiltroDashboardParams filtro) {
        ArchivoCsv archivo = dashboardServicio.exportarCsv(filtro);
        return Response.ok(archivo.contenido(), TEXT_CSV)
            .header(
                "Content-Disposition",
                "attachment; filename=\"" + archivo.nombre() + "\""
            )
            .header("Cache-Control", "no-store")
            .build();
    }
}
