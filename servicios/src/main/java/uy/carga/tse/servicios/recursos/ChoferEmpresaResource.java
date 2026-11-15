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
import uy.carga.tse.datatypes.chofer.DetalleChoferDto;
import uy.carga.tse.datatypes.chofer.FiltroChoferParams;
import uy.carga.tse.datatypes.chofer.ResumenChoferDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

/**
 * Choferes de una empresa. Los funcionarios y las autoridades pueden ver los
 * de cualquier empresa; los encargados, solo los de sus empresas (se chequea
 * en la logica).
 */
@RolesAllowed({ Roles.FUNCIONARIO, Roles.AUTORIDAD, Roles.ENCARGADO_EMPRESA })
@Path("/empresas/{empresaId}/choferes")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class ChoferEmpresaResource {

    private static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "ci",
        "nombre",
        "apellido"
    );

    @Inject
    UsuarioServicioLocal usuarioServicio;

    @GET
    public PaginaDto<ResumenChoferDto> listar(
        @PathParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroChoferParams filtro
    ) {
        return PaginaDto.de(
            usuarioServicio.listarChoferesDeEmpresa(
                empresaId,
                filtro.getSearch(),
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    @GET
    @Path("/{choferId}")
    public DetalleChoferDto obtener(
        @PathParam("empresaId") UUID empresaId,
        @PathParam("choferId") UUID choferId
    ) {
        return usuarioServicio.obtenerChoferDeEmpresa(empresaId, choferId);
    }
}
