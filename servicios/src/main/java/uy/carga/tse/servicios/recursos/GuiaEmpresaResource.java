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
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.guia.GuiaServicioLocal;

/**
 * Guias de una empresa. Los encargados solo pueden ver las de sus empresas y
 * los choferes solo las que tienen asignadas (se chequea en la logica).
 */
@RolesAllowed({ Roles.FUNCIONARIO, Roles.ENCARGADO_EMPRESA, Roles.CHOFER })
@Path("/empresas/{empresaId}/guias")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class GuiaEmpresaResource {

    @Inject
    GuiaServicioLocal guiaServicio;

    @GET
    public PaginaDto<ResumenGuiaDto> listar(
        @PathParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params
    ) {
        return PaginaDto.de(
            guiaServicio.listarPorEmpresa(
                empresaId,
                params.toPageRequest(),
                params.toSorts(GuiaResource.CAMPOS_ORDENABLES)
            )
        );
    }
}
