package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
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
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.vehiculo.VehiculoServicioLocal;

@RolesAllowed({ Roles.ADMINISTRADOR, Roles.AUTORIDAD })
@Path("/vehiculos")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class VehiculoResource {

    private static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "matricula",
        "marca",
        "modelo",
        "peso",
        "capacidad"
    );

    @Inject
    VehiculoServicioLocal vehiculoServicio;

    @Context
    UriInfo uriInfo;

    /** Con {@code empresaId} lista solo los vehiculos de esa empresa. */
    @GET
    public PaginaDto<ResumenVehiculoDto> listar(
        @BeanParam @Valid PaginacionParams params,
        @QueryParam("empresaId") UUID empresaId
    ) {
        var pageRequest = params.toPageRequest();
        var sorts = params.toSorts(CAMPOS_ORDENABLES);
        var pagina =
            empresaId == null
                ? vehiculoServicio.listar(pageRequest, sorts)
                : vehiculoServicio.listarPorEmpresa(
                      empresaId,
                      pageRequest,
                      sorts
                  );
        return PaginaDto.de(pagina);
    }

    @GET
    @Path("/{id}")
    public DetalleVehiculoDto obtener(@PathParam("id") UUID id) {
        return vehiculoServicio.obtener(id);
    }

    @POST
    public Response crear(@Valid CrearVehiculoDto dto) {
        DetalleVehiculoDto creado = vehiculoServicio.crearVehiculo(dto);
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
    public DetalleVehiculoDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarVehiculoDto dto
    ) {
        return vehiculoServicio.modificarVehiculo(id, dto);
    }

    @DELETE
    @Path("/{id}")
    public Response eliminar(@PathParam("id") UUID id) {
        vehiculoServicio.eliminarVehiculo(id);
        return Response.noContent().build();
    }
}
