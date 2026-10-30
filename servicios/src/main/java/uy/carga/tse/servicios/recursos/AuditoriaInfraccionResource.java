package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.FiltroAuditoriaParams;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.infraccion.AuditoriaInfraccionServicioLocal;

/**
 * Pista de auditoria de las infracciones y de las infracciones recurrentes,
 * de solo lectura. Filtros: accion, empresaId, desde y hasta (yyyy-MM-dd,
 * hasta inclusive).
 */
@RolesAllowed(Roles.ADMINISTRADOR)
@Path("/auditorias-infraccion")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class AuditoriaInfraccionResource {

    // El orden es fijo (mas recientes primero): no se acepta sort
    static final Set<String> CAMPOS_ORDENABLES = Set.of();

    @Inject
    AuditoriaInfraccionServicioLocal auditoriaServicio;

    @GET
    public PaginaDto<ResumenAuditoriaInfraccionDto> listar(
        @BeanParam FiltroAuditoriaParams filtro,
        @BeanParam @Valid PaginacionParams params
    ) {
        params.toSorts(CAMPOS_ORDENABLES);
        return PaginaDto.de(
            auditoriaServicio.listar(filtro, params.toPageRequest())
        );
    }

    @GET
    @Path("/{id}")
    public DetalleAuditoriaInfraccionDto obtener(@PathParam("id") UUID id) {
        return auditoriaServicio.obtener(id);
    }
}
