package uy.carga.tse.logica.infraccion;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Mapper(config = ConfiguracionMappers.class)
public interface InfraccionRecurrenteMapper {
    ResumenInfraccionRecurrenteDto aResumen(
        FilaInfraccionRecurrente fila,
        List<UUID> infracciones
    );

    /** null si no se filtra por tipo. */
    default TipoInfraccionRecurrente parsearTipo(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return TipoInfraccionRecurrente.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.TIPO_INFRACCION_INVALIDO,
                "Tipo de infraccion recurrente invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(TipoInfraccionRecurrente.values())
            );
        }
    }
}
