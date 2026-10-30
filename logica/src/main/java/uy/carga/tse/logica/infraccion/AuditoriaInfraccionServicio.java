package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.FiltroAuditoriaParams;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;
import uy.carga.tse.logica.comun.Fechas;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Stateless
public class AuditoriaInfraccionServicio
    implements AuditoriaInfraccionServicioLocal
{

    // Limites del periodo cuando no se filtra por fecha
    static final Instant SIN_DESDE = Instant.EPOCH;
    static final Instant SIN_HASTA = Instant.parse("9999-01-01T00:00:00Z");

    @Inject
    AuditoriaInfraccionRepositorio auditoriaRepositorio;

    @Inject
    AuditoriaInfraccionMapper auditoriaMapper;

    @Override
    public Page<ResumenAuditoriaInfraccionDto> listar(
        FiltroAuditoriaParams filtro,
        PageRequest pageRequest
    ) {
        LocalDate desde = fecha(filtro.getDesde());
        LocalDate hasta = fecha(filtro.getHasta());
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new ValidacionNegocioException(
                CodigoError.RANGO_FECHAS_INVALIDO,
                "La fecha desde no puede ser posterior a la fecha hasta"
            );
        }
        return Persistencia.mapear(
            auditoriaRepositorio.listar(
                auditoriaMapper.parsearAccion(filtro.getAccion()),
                filtro.getEmpresaId(),
                desde == null ? SIN_DESDE : inicioDelDia(desde),
                // hasta es inclusive: corta al inicio del dia siguiente
                hasta == null ? SIN_HASTA : inicioDelDia(hasta.plusDays(1)),
                pageRequest
            ),
            auditoriaMapper::aResumen
        );
    }

    @Override
    public DetalleAuditoriaInfraccionDto obtener(UUID id) {
        return auditoriaRepositorio
            .conDetalle(id)
            .map(auditoriaMapper::aDetalle)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.AUDITORIA_NO_ENCONTRADA,
                    "Registro de auditoria no encontrado: " + id
                )
            );
    }

    private static LocalDate fecha(String valor) {
        return valor == null || valor.isBlank() ? null : Fechas.parsear(valor);
    }

    private static Instant inicioDelDia(LocalDate dia) {
        return dia.atStartOfDay(InfraccionServicio.ZONA).toInstant();
    }
}
