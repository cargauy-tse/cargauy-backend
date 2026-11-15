package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.infraccion.ActaInfraccion;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;

/**
 * Casos de fiscalizacion. Los de una empresa se listan en
 * {@link InfraccionEmpresaResource}. Los administradores solo pueden ver el
 * detalle y el acta (desde la pista de auditoria) y las autoridades, ademas,
 * listar todas; ninguno de los dos presenta descargos ni resuelve. Que el
 * encargado sea de la empresa de la infraccion se chequea en la logica.
 */
@RolesAllowed(Roles.FUNCIONARIO)
@Path("/infracciones")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class InfraccionResource {

    // El orden es fijo (mas recientes primero): no se acepta sort
    static final Set<String> CAMPOS_ORDENABLES = Set.of();

    @Inject
    InfraccionServicioLocal infraccionServicio;

    /**
     * Bandeja de trabajo de los funcionarios. Filtros opcionales por estado
     * (NOTIFICADA, EN_DESCARGO, CONFIRMADA, DESESTIMADA), tipo y
     * empresa. Las autoridades tambien las consultan, de solo lectura.
     */
    @GET
    @RolesAllowed({ Roles.FUNCIONARIO, Roles.AUTORIDAD })
    public PaginaDto<ResumenInfraccionDto> bandeja(
        @QueryParam("estado") String estado,
        @QueryParam("tipo") String tipo,
        @QueryParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params
    ) {
        params.toSorts(CAMPOS_ORDENABLES);
        return PaginaDto.de(
            infraccionServicio.bandeja(
                estado,
                tipo,
                empresaId,
                params.toPageRequest()
            )
        );
    }

    @GET
    @Path("/{id}")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.ENCARGADO_EMPRESA,
        Roles.ADMINISTRADOR,
        Roles.AUTORIDAD,
    })
    public DetalleInfraccionDto obtener(@PathParam("id") UUID id) {
        return infraccionServicio.obtener(id);
    }

    /**
     * Acta de la infraccion en PDF, para descargar: datos del caso,
     * evidencia, descargo y resolucion.
     */
    @GET
    @Path("/{id}/acta")
    @Produces("application/pdf")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.ENCARGADO_EMPRESA,
        Roles.ADMINISTRADOR,
        Roles.AUTORIDAD,
    })
    public Response descargarActa(@PathParam("id") UUID id) {
        ActaInfraccion acta = infraccionServicio.acta(id);
        return Response.ok(acta.contenido())
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + acta.nombreArchivo() + "\""
            )
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .build();
    }

    /** Solo para los encargados de la empresa, dentro del plazo. */
    @POST
    @Path("/{id}/descargo")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public DetalleInfraccionDto presentarDescargo(
        @PathParam("id") UUID id,
        @NotNull @Valid CrearDescargoDto dto
    ) {
        return infraccionServicio.presentarDescargo(id, dto);
    }

    /** Confirma o desestima el caso, con fundamento. */
    @POST
    @Path("/{id}/resolucion")
    public DetalleInfraccionDto resolver(
        @PathParam("id") UUID id,
        @NotNull @Valid ResolverInfraccionDto dto
    ) {
        return infraccionServicio.resolver(id, dto);
    }
}
