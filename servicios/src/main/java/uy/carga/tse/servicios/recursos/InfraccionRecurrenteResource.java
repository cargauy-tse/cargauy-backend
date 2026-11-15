package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.infraccion.InfraccionRecurrenteServicioLocal;

/**
 * Infracciones recurrentes de todas las empresas, para los funcionarios y las
 * autoridades (solo consulta).
 */
@RolesAllowed({ Roles.FUNCIONARIO, Roles.AUTORIDAD })
@Path("/infracciones-recurrentes")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class InfraccionRecurrenteResource {

    static final Set<String> CAMPOS_ORDENABLES = Set.of();

    @Inject
    InfraccionRecurrenteServicioLocal infraccionRecurrenteServicio;

    @GET
    public PaginaDto<ResumenInfraccionRecurrenteDto> listar(
        @QueryParam("tipo") String tipo,
        @QueryParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params
    ) {
        params.toSorts(CAMPOS_ORDENABLES);
        return PaginaDto.de(
            infraccionRecurrenteServicio.listar(
                tipo,
                empresaId,
                params.toPageRequest()
            )
        );
    }
}
