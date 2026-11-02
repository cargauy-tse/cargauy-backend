package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.nodo.ConfiguracionNodosDto;
import uy.carga.tse.datatypes.nodo.CrearNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.DetalleNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.ModificarNodoPerifericoDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.nodo.NodoPerifericoServicioLocal;

/**
 * Nodos perifericos (pagina de nodos del backoffice). Encender, apagar y
 * verificar solo aplican a los de tracking; si el nodo no responde, 503
 * NODO_PERIFERICO_SIN_RESPUESTA (y queda SIN_RESPUESTA en la tabla).
 */
@RolesAllowed(Roles.ADMINISTRADOR)
@Path("/nodos-perifericos")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class NodoPerifericoResource {

    static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "tipo",
        "nombre",
        "estado",
        "ultimoChequeo",
        "creado"
    );

    @Inject
    NodoPerifericoServicioLocal nodoServicio;

    @Context
    UriInfo uriInfo;

    /** @param tipo TRACKING, BALANZAS o PDI; sin el, todos */
    @GET
    public PaginaDto<DetalleNodoPerifericoDto> listar(
        @QueryParam("tipo") String tipo,
        @BeanParam @Valid PaginacionParams params
    ) {
        return PaginaDto.de(
            nodoServicio.listar(
                tipo,
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    @GET
    @Path("/configuracion")
    public ConfiguracionNodosDto obtenerConfiguracion() {
        return nodoServicio.obtenerConfiguracion();
    }

    @PUT
    @Path("/configuracion")
    public ConfiguracionNodosDto modificarConfiguracion(
        @NotNull @Valid ConfiguracionNodosDto dto
    ) {
        return nodoServicio.modificarConfiguracion(dto);
    }

    @GET
    @Path("/{id}")
    public DetalleNodoPerifericoDto obtener(@PathParam("id") UUID id) {
        return nodoServicio.obtener(id);
    }

    @POST
    public Response crear(@NotNull @Valid CrearNodoPerifericoDto dto) {
        DetalleNodoPerifericoDto creado = nodoServicio.crear(dto);
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creado.id().toString())
                .build()
        )
            .entity(creado)
            .build();
    }

    @PUT
    @Path("/{id}")
    public DetalleNodoPerifericoDto modificar(
        @PathParam("id") UUID id,
        @NotNull @Valid ModificarNodoPerifericoDto dto
    ) {
        return nodoServicio.modificar(id, dto);
    }

    @DELETE
    @Path("/{id}")
    public Response eliminar(@PathParam("id") UUID id) {
        nodoServicio.eliminar(id);
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/encender")
    public DetalleNodoPerifericoDto encender(@PathParam("id") UUID id) {
        return nodoServicio.encender(id);
    }

    @POST
    @Path("/{id}/apagar")
    public DetalleNodoPerifericoDto apagar(@PathParam("id") UUID id) {
        return nodoServicio.apagar(id);
    }

    @POST
    @Path("/{id}/verificar")
    public DetalleNodoPerifericoDto verificar(@PathParam("id") UUID id) {
        return nodoServicio.verificar(id);
    }
}
