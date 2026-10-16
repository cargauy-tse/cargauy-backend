package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.guia.GuiaServicioLocal;

/**
 * Guias. Las de una empresa se listan en {@link GuiaEmpresaResource}. Quien
 * ve cada guia se chequea en la logica.
 */
@Path("/guias")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class GuiaResource {

    static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "fecha",
        "origen",
        "destino",
        "estado",
        "pesoCarga",
        "creado"
    );

    @Inject
    GuiaServicioLocal guiaServicio;

    @Context
    UriInfo uriInfo;

    /** Solo para los encargados de la empresa de la guia. */
    @POST
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public Response crear(@Valid CrearGuiaDto dto) {
        DetalleGuiaDto creada = guiaServicio.crearGuia(dto);
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creada.id().toString())
                .build()
        )
            .entity(creada)
            .build();
    }

    /**
     * Funcionarios: cualquier guia. Encargados: las de sus empresas. Choferes:
     * las que tienen asignadas.
     */
    @GET
    @Path("/{id}")
    @RolesAllowed({ Roles.FUNCIONARIO, Roles.ENCARGADO_EMPRESA, Roles.CHOFER })
    public DetalleGuiaDto obtener(@PathParam("id") UUID id) {
        return guiaServicio.obtener(id);
    }

    /**
     * Solo para los encargados de la empresa de la guia, y solo antes del
     * viaje.
     */
    @PUT
    @Path("/{id}")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public DetalleGuiaDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarGuiaDto dto
    ) {
        return guiaServicio.modificarGuia(id, dto);
    }
}
