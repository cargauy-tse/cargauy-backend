package uy.carga.tse.logica.infraccion;

import java.util.Arrays;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.AuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.AutorDto;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.DetalleResolucionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.entidades.AuditoriaInfraccion;
import uy.carga.tse.entidades.Descargo;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.Resolucion;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Mapper(config = ConfiguracionMappers.class)
public interface InfraccionMapper {
    String CONFIRMAR = "CONFIRMAR";
    String DESESTIMAR = "DESESTIMAR";

    /**
     * Sin empresa ni vehiculo: los asigna el servicio. El estado no tiene
     * setter (nace NOTIFICADA) y el resto lo completa el ciclo de vida.
     */
    @Mapping(
        target = "evidencia",
        defaultExpression = "java(java.util.Map.of())"
    )
    @Mapping(target = "limiteDescargo", ignore = true)
    @Mapping(target = "empresa", ignore = true)
    @Mapping(target = "vehiculo", ignore = true)
    @Mapping(target = "infraccionRecurrente", ignore = true)
    @Mapping(target = "descargo", ignore = true)
    @Mapping(target = "resolucion", ignore = true)
    @Mapping(target = "auditorias", ignore = true)
    @Mapping(target = "notificaciones", ignore = true)
    Infraccion aEntidad(NuevaInfraccion nueva);

    /** Sin fecha, infraccion ni autor: los asigna el servicio. */
    @Mapping(target = "descripcion", qualifiedByName = "recortar")
    @Mapping(target = "fecha", ignore = true)
    @Mapping(target = "infraccion", ignore = true)
    @Mapping(target = "autor", ignore = true)
    Descargo aDescargo(CrearDescargoDto dto);

    /** Sin fecha, infraccion ni autor: los asigna el servicio. */
    @Mapping(target = "fundamento", qualifiedByName = "recortar")
    @Mapping(target = "fecha", ignore = true)
    @Mapping(target = "infraccion", ignore = true)
    @Mapping(target = "autor", ignore = true)
    Resolucion aResolucion(ResolverInfraccionDto dto);

    ResumenInfraccionDto aResumen(FilaInfraccion fila);

    /**
     * La infraccion tiene que venir con la empresa, el vehiculo, el descargo
     * y la resolucion cargados (ver InfraccionRepositorio#conDetalle). La
     * auditoria va aparte porque se trae con sus usuarios; vacia si el caller
     * no la puede ver.
     */
    @Mapping(target = "empresaId", source = "infraccion.empresa.id")
    @Mapping(target = "empresaNombre", source = "infraccion.empresa.nombre")
    @Mapping(target = "vehiculoId", source = "infraccion.vehiculo.id")
    @Mapping(target = "matricula", source = "infraccion.vehiculo.matricula")
    @Mapping(
        target = "resolucion",
        source = "infraccion",
        qualifiedByName = "resolucion"
    )
    @Mapping(target = "auditoria", source = "auditoria")
    @Mapping(
        target = "puedePresentarDescargo",
        source = "puedePresentarDescargo"
    )
    @Mapping(target = "puedeResolver", source = "puedeResolver")
    DetalleInfraccionDto aDetalle(
        Infraccion infraccion,
        List<AuditoriaInfraccion> auditoria,
        boolean puedePresentarDescargo,
        boolean puedeResolver
    );

    @Mapping(target = "presentado", source = "creado")
    DetalleDescargoDto aDetalleDescargo(Descargo descargo);

    AutorDto aAutor(Usuario usuario);

    /** El usuario tiene que venir cargado (ver deInfraccion). */
    @Mapping(target = "usuarioId", source = "usuario.id")
    @Mapping(
        target = "usuarioNombre",
        source = "usuario",
        qualifiedByName = "nombreCompleto"
    )
    AuditoriaInfraccionDto aDto(AuditoriaInfraccion registro);

    /** La decision sale del estado final de la infraccion. */
    @Named("resolucion")
    default DetalleResolucionDto resolucion(Infraccion infraccion) {
        Resolucion r = infraccion.getResolucion();
        if (r == null) {
            return null;
        }
        return new DetalleResolucionDto(
            infraccion.getEstado() == EstadoInfraccion.CONFIRMADA
                ? CONFIRMAR
                : DESESTIMAR,
            r.getFundamento(),
            r.getCreado(),
            aAutor(r.getAutor())
        );
    }

    @Named("nombreCompleto")
    default String nombreCompleto(Usuario usuario) {
        return usuario == null
            ? null
            : usuario.getNombre() + " " + usuario.getApellido();
    }

    @Named("recortar")
    default String recortar(String valor) {
        return valor.trim();
    }

    /** CONFIRMAR -> CONFIRMADA, DESESTIMAR -> DESESTIMADA. */
    default EstadoInfraccion parsearDecision(String valor) {
        return switch (valor.trim().toUpperCase()) {
            case CONFIRMAR -> EstadoInfraccion.CONFIRMADA;
            case DESESTIMAR -> EstadoInfraccion.DESESTIMADA;
            default -> throw new ValidacionNegocioException(
                CodigoError.DECISION_INVALIDA,
                "Decision invalida: " +
                    valor +
                    ". Valores posibles: [" +
                    CONFIRMAR +
                    ", " +
                    DESESTIMAR +
                    "]"
            );
        };
    }

    /** null si no se filtra por estado. */
    default EstadoInfraccion parsearEstado(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return EstadoInfraccion.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.ESTADO_INFRACCION_INVALIDO,
                "Estado invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(EstadoInfraccion.values())
            );
        }
    }

    /** null si no se filtra por tipo. */
    default TipoInfraccion parsearTipo(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return TipoInfraccion.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.TIPO_INFRACCION_INVALIDO,
                "Tipo de infraccion invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(TipoInfraccion.values())
            );
        }
    }
}
