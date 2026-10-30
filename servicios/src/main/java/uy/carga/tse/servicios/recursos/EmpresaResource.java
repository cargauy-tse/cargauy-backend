package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.FiltroEmpresaParams;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.datatypes.permiso.DatosPermisoDto;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.empresa.EmpresaServicioLocal;

/**
 * Empresas transportistas. Las gestionan los funcionarios (alta, baja,
 * modificacion); las autoridades solo las consultan y el encargado ve y
 * actualiza las suyas. El administrador no tiene acceso: gestiona usuarios,
 * roles y nodos perifericos, no empresas.
 */
@RolesAllowed({ Roles.FUNCIONARIO, Roles.AUTORIDAD })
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
    EmpresaServicioLocal empresaServicio;

    @Context
    UriInfo uriInfo;

    @GET
    public PaginaDto<ResumenEmpresaDto> listar(
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroEmpresaParams filtro
    ) {
        return PaginaDto.de(
            empresaServicio.listar(
                filtro.getSearch(),
                filtro.getRubro(),
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    /**
     * Todas las empresas por nombre, sin paginar, para el administrador (por
     * ejemplo para elegir una al dar de alta choferes o encargados).
     * {@code soloActivas=true} excluye las dadas de baja.
     */
    @GET
    @Path("/todas")
    @RolesAllowed(Roles.ADMINISTRADOR)
    public List<ResumenEmpresaDto> listarTodas(
        @QueryParam("soloActivas") @DefaultValue("false") boolean soloActivas
    ) {
        return empresaServicio.listarTodas(soloActivas);
    }

    /**
     * Empresas del encargado (las que gestiona) o del chofer (para las que
     * trabaja), para elegir con cual trabajar.
     */
    @GET
    @Path("/mias")
    @RolesAllowed({ Roles.ENCARGADO_EMPRESA, Roles.CHOFER })
    public List<ResumenEmpresaDto> listarMias() {
        return empresaServicio.listarMias();
    }

    /** El encargado solo ve las suyas (control en EmpresaServicio). */
    @GET
    @Path("/{id}")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.AUTORIDAD,
        Roles.ENCARGADO_EMPRESA,
    })
    public DetalleEmpresaDto obtener(@PathParam("id") UUID id) {
        return empresaServicio.obtener(id);
    }

    /** Alta de empresa (caso de uso 3.4.8). */
    @POST
    @RolesAllowed(Roles.FUNCIONARIO)
    public Response crear(@Valid CrearEmpresaDto dto) {
        DetalleEmpresaDto creada = empresaServicio.crearEmpresa(dto);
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
     * El encargado solo modifica las suyas y sin cambiar el rubro (control en
     * EmpresaServicio).
     */
    @PUT
    @Path("/{id}")
    @RolesAllowed({ Roles.FUNCIONARIO, Roles.ENCARGADO_EMPRESA })
    public DetalleEmpresaDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarEmpresaDto dto
    ) {
        return empresaServicio.modificarEmpresa(id, dto);
    }

    /**
     * Baja logica: la empresa y su historia se conservan, pero ya no puede
     * modificarse ni registrar vehiculos, guias o permisos.
     */
    @DELETE
    @Path("/{id}")
    @RolesAllowed(Roles.FUNCIONARIO)
    public Response eliminar(@PathParam("id") UUID id) {
        empresaServicio.eliminarEmpresa(id);
        return Response.noContent().build();
    }

    /**
     * Agrega un permiso a la empresa (multipart: codigoValidacion,
     * fechaVencimiento en formato yyyy-MM-dd y archivo PDF). Una empresa
     * puede tener varios vigentes a la vez; el codigo no se repite dentro de
     * la empresa. Solo para los encargados de la empresa.
     */
    @POST
    @Path("/{id}/permisos")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public Response crearPermiso(
        @PathParam("id") UUID id,
        @BeanParam @Valid DatosPermisoDto dto,
        @FormParam("archivo") @NotNull EntityPart archivo
    ) {
        DetallePermisoDto creado = empresaServicio.crearPermiso(
            id,
            dto,
            subido(archivo)
        );
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creado.id().toString())
                .build()
        )
            .entity(creado)
            .build();
    }

    /** Reemplaza los datos y el archivo de un permiso (mismo multipart). */
    @PUT
    @Path("/{id}/permisos/{permisoId}")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public DetallePermisoDto reemplazarPermiso(
        @PathParam("id") UUID id,
        @PathParam("permisoId") UUID permisoId,
        @BeanParam @Valid DatosPermisoDto dto,
        @FormParam("archivo") @NotNull EntityPart archivo
    ) {
        return empresaServicio.reemplazarPermiso(
            id,
            permisoId,
            dto,
            subido(archivo)
        );
    }

    @DELETE
    @Path("/{id}/permisos/{permisoId}")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public Response eliminarPermiso(
        @PathParam("id") UUID id,
        @PathParam("permisoId") UUID permisoId
    ) {
        empresaServicio.eliminarPermiso(id, permisoId);
        return Response.noContent().build();
    }

    private static ArchivoSubido subido(EntityPart archivo) {
        return new ArchivoSubido(
            archivo.getFileName().orElse(null),
            archivo.getContent()
        );
    }
}
