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
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;

/**
 * Infracciones de una empresa. Los funcionarios pueden listar las de cualquier
 * empresa; los encargados, solo las de sus empresas (se chequea en la logica).
 */
@RolesAllowed({ Roles.FUNCIONARIO, Roles.ENCARGADO_EMPRESA })
@Path("/empresas/{empresaId}/infracciones")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class InfraccionEmpresaResource {

    @Inject
    InfraccionServicioLocal infraccionServicio;

    @GET
    public PaginaDto<ResumenInfraccionDto> listar(
        @PathParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params
    ) {
        params.toSorts(InfraccionResource.CAMPOS_ORDENABLES);
        return PaginaDto.de(
            infraccionServicio.listarDeEmpresa(
                empresaId,
                params.toPageRequest()
            )
        );
    }
}
