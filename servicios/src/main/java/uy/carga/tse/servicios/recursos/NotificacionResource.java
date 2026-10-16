package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.notificacion.CantidadNotificacionesDto;
import uy.carga.tse.datatypes.notificacion.ResumenNotificacionDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.notificacion.NotificacionServicioLocal;

/** Notificaciones del encargado autenticado. */
@RolesAllowed(Roles.ENCARGADO_EMPRESA)
@Path("/notificaciones")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class NotificacionResource {

    @Inject
    NotificacionServicioLocal notificacionServicio;

    /** De la mas nueva a la mas vieja; el orden es fijo. */
    @GET
    public PaginaDto<ResumenNotificacionDto> listar(
        @QueryParam("soloNoLeidas") @DefaultValue("false") boolean soloNoLeidas,
        @BeanParam @Valid PaginacionParams params
    ) {
        params.toSorts(Set.of());
        return PaginaDto.de(
            notificacionServicio.listar(soloNoLeidas, params.toPageRequest())
        );
    }

    @GET
    @Path("/no-leidas")
    public CantidadNotificacionesDto contarNoLeidas() {
        return notificacionServicio.contarNoLeidas();
    }

    @POST
    @Path("/{id}/leida")
    public void marcarLeida(@PathParam("id") UUID id) {
        notificacionServicio.marcarLeida(id);
    }

    @POST
    @Path("/leidas")
    public void marcarTodasLeidas() {
        notificacionServicio.marcarTodasLeidas();
    }
}
