package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.guia.FiltroGuiaParams;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.guia.GuiaServicioLocal;

/**
 * Guias de una empresa. Los funcionarios y las autoridades ven las de
 * cualquier empresa, los encargados solo las de sus empresas y los choferes
 * solo las que tienen asignadas (se chequea en la logica).
 */
@RolesAllowed({
    Roles.FUNCIONARIO,
    Roles.AUTORIDAD,
    Roles.ENCARGADO_EMPRESA,
    Roles.CHOFER,
})
@Path("/empresas/{empresaId}/guias")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class GuiaEmpresaResource {

    @Inject
    GuiaServicioLocal guiaServicio;

    /**
     * Filtros opcionales: search (matricula del vehiculo), estado, rubro
     * y tipoCarga (se repiten para pedir varios). Los choferes solo filtran por estado.
     */
    @GET
    public PaginaDto<ResumenGuiaDto> listar(
        @PathParam("empresaId") UUID empresaId,
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroGuiaParams filtro
    ) {
        return PaginaDto.de(
            guiaServicio.listarPorEmpresa(
                empresaId,
                filtro.getSearch(),
                filtro.getEstado(),
                filtro.getRubro(),
                filtro.getTipoCarga(),
                params.toPageRequest(),
                params.toSorts(GuiaResource.CAMPOS_ORDENABLES)
            )
        );
    }

    /**
     * Vehiculos que se pueden asignar a una guia con esa fecha (yyyy-MM-dd)
     * y peso de carga (kg), con los viajes que ya tienen ese dia. Al
     * modificar una guia se pasa su id en guiaId para no contarla. Solo para
     * los encargados de la empresa.
     */
    @GET
    @Path("/vehiculos-disponibles")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public List<ResumenVehiculoDto> vehiculosDisponibles(
        @PathParam("empresaId") UUID empresaId,
        @QueryParam("fecha") @NotBlank String fecha,
        @QueryParam("pesoCarga") @NotNull @Positive BigDecimal pesoCarga,
        @QueryParam("guiaId") UUID guiaId
    ) {
        return guiaServicio.vehiculosDisponibles(
            empresaId,
            fecha,
            pesoCarga,
            guiaId
        );
    }

    /**
     * Choferes activos de la empresa, con los viajes que ya tienen en esa
     * fecha (yyyy-MM-dd). Al modificar una guia se pasa su id en guiaId para
     * no contarla. Solo para los encargados de la empresa.
     */
    @GET
    @Path("/choferes-disponibles")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public List<ChoferDisponibleDto> choferesDisponibles(
        @PathParam("empresaId") UUID empresaId,
        @QueryParam("fecha") @NotBlank String fecha,
        @QueryParam("guiaId") UUID guiaId
    ) {
        return guiaServicio.choferesDisponibles(empresaId, fecha, guiaId);
    }
}
