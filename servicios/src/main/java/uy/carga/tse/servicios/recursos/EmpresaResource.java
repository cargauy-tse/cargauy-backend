package uy.carga.tse.servicios.recursos;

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
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDTO;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.logica.EmpresaServicio;
import uy.carga.tse.servicios.mapeo.EmpresaMapper;

// TODO: restringir por rol cuando exista la autenticacion
@Path("/empresas")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EmpresaResource {

    private static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "nombre",
        "razonSocial",
        "numero",
        "rubro"
    );

    @Inject
    EmpresaServicio empresaServicio;

    @Context
    UriInfo uriInfo;

    @GET
    public PaginaDTO<ResumenEmpresaDto> listar(
        @BeanParam @Valid PaginacionParams params
    ) {
        return PaginaDTO.de(
            empresaServicio.listar(
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            ),
            EmpresaMapper::aResumen
        );
    }

    @GET
    @Path("/{id}")
    public DetalleEmpresaDto obtener(@PathParam("id") UUID id) {
        return EmpresaMapper.aDetalle(empresaServicio.obtener(id));
    }

    @POST
    public Response crear(@Valid CrearEmpresaDto dto) {
        Empresa creada = empresaServicio.crearEmpresa(
            EmpresaMapper.aEntidad(dto)
        );
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creada.getId().toString())
                .build()
        )
            .entity(EmpresaMapper.aDetalle(creada))
            .build();
    }

    @PUT
    @Path("/{id}")
    public DetalleEmpresaDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarEmpresaDto dto
    ) {
        return EmpresaMapper.aDetalle(
            empresaServicio.modificarEmpresa(id, EmpresaMapper.aEntidad(dto))
        );
    }

    @DELETE
    @Path("/{id}")
    public Response eliminar(@PathParam("id") UUID id) {
        empresaServicio.eliminarEmpresa(id);
        return Response.noContent().build();
    }
}
