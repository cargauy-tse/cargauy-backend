package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.FiltroAuditoriaParams;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;

/**
 * Consulta de la pista de auditoria de las infracciones y de las
 * infracciones recurrentes, para los administradores. Es de solo lectura:
 * los registros los agregan los servicios de infracciones.
 */
@Local
public interface AuditoriaInfraccionServicioLocal {
    /**
     * De la mas reciente a la mas vieja. Filtros opcionales por accion,
     * empresa y periodo (dias en hora de Uruguay, hasta inclusive).
     */
    Page<ResumenAuditoriaInfraccionDto> listar(
        FiltroAuditoriaParams filtro,
        PageRequest pageRequest
    );

    DetalleAuditoriaInfraccionDto obtener(UUID id);
}
