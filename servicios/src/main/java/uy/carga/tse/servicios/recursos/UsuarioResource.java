package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.BeanParam;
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
import uy.carga.tse.datatypes.paginacion.PaginaDTO;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.logica.UsuarioServicio;
import uy.carga.tse.servicios.mapeo.UsuarioMapper;

// TODO: restringir por rol (solo ADMINISTRADOR) cuando exista la autenticacion
@Path("/usuarios")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class UsuarioResource {

    private static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "ci",
        "nombre",
        "apellido",
        "email"
    );

    @Inject
    UsuarioServicio usuarioServicio;

    @Context
    UriInfo uriInfo;

    @GET
    public PaginaDTO<ResumenUsuarioDto> listar(
        @BeanParam @Valid PaginacionParams params
    ) {
        return PaginaDTO.de(
            usuarioServicio.listar(
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            ),
            UsuarioMapper::aResumen
        );
    }

    @GET
    @Path("/{id}")
    public DetalleUsuarioDto obtener(@PathParam("id") UUID id) {
        return UsuarioMapper.aDetalle(usuarioServicio.obtener(id));
    }

    @POST
    public Response crear(@Valid CrearUsuarioDto dto) {
        Usuario creado = usuarioServicio.crearUsuarioInterno(
            UsuarioMapper.aEntidad(dto),
            UsuarioMapper.aRol(dto),
            dto.contrasenia().toCharArray()
        );
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creado.getId().toString())
                .build()
        )
            .entity(UsuarioMapper.aDetalle(creado))
            .build();
    }

    @PUT
    @Path("/{id}")
    public DetalleUsuarioDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarUsuarioDto dto
    ) {
        return UsuarioMapper.aDetalle(
            usuarioServicio.modificarUsuario(id, UsuarioMapper.aEntidad(dto))
        );
    }
}
