package uy.carga.tse.logica.infraccion;

import java.util.Arrays;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Mapper(config = ConfiguracionMappers.class)
public interface AuditoriaInfraccionMapper {
    @Mapping(target = "tipo", source = "fila", qualifiedByName = "tipo")
    @Mapping(
        target = "usuarioNombre",
        source = "fila",
        qualifiedByName = "usuarioNombre"
    )
    ResumenAuditoriaInfraccionDto aResumen(FilaAuditoriaInfraccion fila);

    @Mapping(target = "tipo", source = "fila", qualifiedByName = "tipo")
    @Mapping(
        target = "usuarioNombre",
        source = "fila",
        qualifiedByName = "usuarioNombre"
    )
    DetalleAuditoriaInfraccionDto aDetalle(FilaAuditoriaInfraccion fila);

    /** El de la infraccion o, si el registro es de una recurrente, el suyo. */
    @Named("tipo")
    default String tipo(FilaAuditoriaInfraccion fila) {
        if (fila.tipoInfraccion() != null) {
            return fila.tipoInfraccion().name();
        }
        return fila.tipoRecurrente() == null
            ? null
            : fila.tipoRecurrente().name();
    }

    @Named("usuarioNombre")
    default String usuarioNombre(FilaAuditoriaInfraccion fila) {
        return fila.usuarioId() == null
            ? null
            : fila.usuarioNombre() + " " + fila.usuarioApellido();
    }

    /** null si no se filtra por accion. */
    default AccionInfraccion parsearAccion(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return AccionInfraccion.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.ACCION_AUDITORIA_INVALIDA,
                "Accion invalida: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(AccionInfraccion.values())
            );
        }
    }
}
