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
import uy.carga.tse.datatypes.encargado.FiltroEncargadoParams;
import uy.carga.tse.datatypes.encargado.ResumenEncargadoDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

/**
 * Encargados de una empresa. Solo los funcionarios los listan.
 */
@RolesAllowed(Roles.FUNCIONARIO)
@Path("/empresas/{empresaId}/encargados")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class EncargadoEmpresaResource {

    private static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "ci",
        "nombre",
        "apellido"
    );

    @Inject
    UsuarioServicioLocal usuarioServicio;

    @GET
    public PaginaDto<ResumenEncargadoDto> listar(
        @PathParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroEncargadoParams filtro
    ) {
        return PaginaDto.de(
            usuarioServicio.listarEncargadosDeEmpresa(
                empresaId,
                filtro.getSearch(),
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }
}
