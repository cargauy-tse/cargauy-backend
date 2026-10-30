package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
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
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.datatypes.usuario.AgregarCiudadanoDto;
import uy.carga.tse.datatypes.usuario.AgregarFuncionarioDto;
import uy.carga.tse.datatypes.usuario.AsignarRolDto;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.FiltroUsuarioParams;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.autenticacion.RolesUsuario;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

@RolesAllowed(Roles.ADMINISTRADOR)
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
    UsuarioServicioLocal usuarioServicio;

    @Context
    UriInfo uriInfo;

    @GET
    public PaginaDto<ResumenUsuarioDto> listar(
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroUsuarioParams filtro
    ) {
        return PaginaDto.de(
            usuarioServicio.listar(
                filtro.getSearch(),
                filtro.getEstado(),
                RolesUsuario.parsear(filtro.getRol()),
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    @GET
    @Path("/{id}")
    public DetalleUsuarioDto obtener(@PathParam("id") UUID id) {
        return usuarioServicio.obtener(id);
    }

    @POST
    public Response crearUsuarioInterno(@Valid CrearUsuarioDto dto) {
        return creado(usuarioServicio.crearUsuarioInterno(dto));
    }

    @POST
    @Path("/funcionarios")
    public Response agregarFuncionario(@Valid AgregarFuncionarioDto dto) {
        return creado(usuarioServicio.agregarFuncionario(dto.ci()));
    }

    @POST
    @Path("/ciudadanos")
    @RolesAllowed({
        Roles.ADMINISTRADOR,
        Roles.FUNCIONARIO,
        Roles.ENCARGADO_EMPRESA,
    })
    public Response agregarCiudadano(@Valid AgregarCiudadanoDto dto) {
        Rol rol = rolCiudadano(dto.rol());
        return creado(
            rol == Rol.CHOFER
                ? usuarioServicio.agregarChofer(dto.ci(), dto.empresaId())
                : usuarioServicio.agregarEncargado(dto.ci(), dto.empresaId())
        );
    }

    @POST
    @Path("/{id}/roles")
    public DetalleUsuarioDto asignarRol(
        @PathParam("id") UUID id,
        @Valid AsignarRolDto dto
    ) {
        return usuarioServicio.asignarRol(id, dto);
    }

    @PUT
    @Path("/{id}")
    public DetalleUsuarioDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarUsuarioDto dto
    ) {
        return usuarioServicio.modificarUsuario(id, dto);
    }

    @PUT
    @Path("/{id}/baja")
    public DetalleUsuarioDto darDeBaja(@PathParam("id") UUID id) {
        return usuarioServicio.darDeBaja(id);
    }

    @PUT
    @Path("/{id}/alta")
    public DetalleUsuarioDto darDeAlta(@PathParam("id") UUID id) {
        return usuarioServicio.darDeAlta(id);
    }

    private Response creado(DetalleUsuarioDto usuario) {
        return Response.created(
            uriInfo
                .getBaseUriBuilder()
                .path(UsuarioResource.class)
                .path(usuario.id().toString())
                .build()
        )
            .entity(usuario)
            .build();
    }

    private static Rol rolCiudadano(String valor) {
        try {
            Rol rol = Rol.valueOf(valor.trim().toUpperCase());
            if (rol == Rol.CHOFER || rol == Rol.ENCARGADO_EMPRESA) {
                return rol;
            }
        } catch (IllegalArgumentException ignored) {
            // se informa abajo, igual que un rol de otro tipo
        }
        throw new ValidacionNegocioException(
            CodigoError.ROL_INVALIDO,
            "Rol invalido: " +
                valor +
                ". Valores posibles: CHOFER, ENCARGADO_EMPRESA"
        );
    }
}
