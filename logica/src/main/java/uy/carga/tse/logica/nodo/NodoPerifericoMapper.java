package uy.carga.tse.logica.nodo;

import java.util.Arrays;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.nodo.CrearNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.DetalleNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.ModificarNodoPerifericoDto;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.tracking.ActividadProveedor;

@Mapper(config = ConfiguracionMappers.class)
public interface NodoPerifericoMapper {
    /** Recien dado de alta: estado DESCONOCIDO hasta el primer chequeo. */
    @Mapping(target = "tipo", source = "tipo", qualifiedByName = "tipo")
    @Mapping(target = "estado", ignore = true)
    @Mapping(target = "ultimoChequeo", ignore = true)
    @Mapping(target = "ultimoError", ignore = true)
    @Mapping(target = "ultimaAuditoriaPesaje", ignore = true)
    NodoPeriferico aEntidad(CrearNodoPerifericoDto dto);

    @Mapping(target = "tipo", ignore = true)
    @Mapping(target = "estado", ignore = true)
    @Mapping(target = "ultimoChequeo", ignore = true)
    @Mapping(target = "ultimoError", ignore = true)
    @Mapping(target = "ultimaAuditoriaPesaje", ignore = true)
    void actualizar(
        ModificarNodoPerifericoDto dto,
        @MappingTarget NodoPeriferico nodo
    );

    /** {@code actividad} es null en los nodos que no son de tracking. */
    @Mapping(target = "id", source = "nodo.id")
    @Mapping(target = "creado", source = "nodo.creado")
    DetalleNodoPerifericoDto aDetalle(
        NodoPeriferico nodo,
        ActividadProveedor actividad
    );

    @Named("tipo")
    default TipoNodoPeriferico tipo(String valor) {
        return parsearTipo(valor);
    }

    static TipoNodoPeriferico parsearTipo(String valor) {
        try {
            return TipoNodoPeriferico.valueOf(valor.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.TIPO_NODO_INVALIDO,
                "Tipo de nodo invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(TipoNodoPeriferico.values())
            );
        }
    }
}
