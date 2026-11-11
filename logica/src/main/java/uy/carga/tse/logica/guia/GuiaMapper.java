package uy.carga.tse.logica.guia;

import java.util.Arrays;
import org.locationtech.jts.geom.Point;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.Coordenadas;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.EmpresaMapper;

@Mapper(config = ConfiguracionMappers.class)
public interface GuiaMapper {
    /** Sin empresa, vehiculo, chofer ni estado: los asigna el servicio. */
    @Mapping(target = "rubroCliente", qualifiedByName = "rubro")
    @Mapping(target = "tipoCarga", qualifiedByName = "tipoCarga")
    @Mapping(target = "origen", qualifiedByName = "recortar")
    @Mapping(target = "destino", qualifiedByName = "recortar")
    @Mapping(target = "estado", ignore = true)
    @Mapping(target = "empresa", ignore = true)
    @Mapping(target = "vehiculo", ignore = true)
    @Mapping(target = "chofer", ignore = true)
    @Mapping(target = "eventos", ignore = true)
    Guia aEntidad(CrearGuiaDto dto);

    /** Igual que aEntidad: las asociaciones y el estado los asigna el servicio. */
    @Mapping(target = "rubroCliente", qualifiedByName = "rubro")
    @Mapping(target = "tipoCarga", qualifiedByName = "tipoCarga")
    @Mapping(target = "origen", qualifiedByName = "recortar")
    @Mapping(target = "destino", qualifiedByName = "recortar")
    @Mapping(target = "estado", ignore = true)
    @Mapping(target = "empresa", ignore = true)
    @Mapping(target = "vehiculo", ignore = true)
    @Mapping(target = "chofer", ignore = true)
    @Mapping(target = "eventos", ignore = true)
    void actualizar(ModificarGuiaDto dto, @MappingTarget Guia guia);

    // Ids de las asociaciones. El del usuario del chofer necesita el chofer
    // cargado (ver GuiaRepositorio). La matricula y el nombre del chofer
    // vienen de la asignacion (null si no se consulto)
    @Mapping(target = "empresaId", source = "guia.empresa.id")
    @Mapping(target = "vehiculoId", source = "guia.vehiculo.id")
    @Mapping(target = "choferId", source = "guia.chofer.usuario.id")
    @Mapping(
        target = "vehiculoMatricula",
        source = "asignacion.vehiculoMatricula"
    )
    @Mapping(target = "choferNombre", source = "asignacion.choferNombre")
    @Mapping(target = "choferApellido", source = "asignacion.choferApellido")
    DetalleGuiaDto aDetalle(Guia guia, AsignacionGuia asignacion);

    @Mapping(target = "empresaId", source = "guia.empresa.id")
    @Mapping(target = "vehiculoId", source = "guia.vehiculo.id")
    @Mapping(target = "choferId", source = "guia.chofer.usuario.id")
    @Mapping(
        target = "vehiculoMatricula",
        source = "asignacion.vehiculoMatricula"
    )
    @Mapping(target = "choferNombre", source = "asignacion.choferNombre")
    @Mapping(target = "choferApellido", source = "asignacion.choferApellido")
    ResumenGuiaDto aResumen(Guia guia, AsignacionGuia asignacion);

    // La empresa tiene que venir cargada (ver GuiaRepositorio#todas y #todasConBusqueda)
    @Mapping(target = "empresaId", source = "guia.empresa.id")
    @Mapping(target = "empresaNombre", source = "guia.empresa.nombre")
    @Mapping(target = "vehiculoId", source = "guia.vehiculo.id")
    @Mapping(target = "choferId", source = "guia.chofer.usuario.id")
    @Mapping(
        target = "vehiculoMatricula",
        source = "asignacion.vehiculoMatricula"
    )
    @Mapping(target = "choferNombre", source = "asignacion.choferNombre")
    @Mapping(target = "choferApellido", source = "asignacion.choferApellido")
    ResumenGuiaFuncionarioDto aResumenFuncionario(
        Guia guia,
        AsignacionGuia asignacion
    );

    // ITV y PNC vienen con el vehiculo (ver VehiculoRepositorio)
    @Mapping(target = "id", source = "vehiculo.id")
    @Mapping(target = "matricula", source = "vehiculo.matricula")
    @Mapping(target = "marca", source = "vehiculo.marca")
    @Mapping(target = "modelo", source = "vehiculo.modelo")
    @Mapping(target = "capacidad", source = "vehiculo.capacidad")
    @Mapping(target = "empresaId", source = "vehiculo.empresa.id")
    @Mapping(
        target = "vencimientoItv",
        source = "vehiculo.inspeccionTecnicaVehicular.fechaVencimiento"
    )
    @Mapping(
        target = "vencimientoPnc",
        source = "vehiculo.permisoNacionalDeCirculacion.fechaVencimiento"
    )
    @Mapping(target = "viajesEseDia", source = "viajesEseDia")
    ResumenVehiculoDto aResumenVehiculo(Vehiculo vehiculo, int viajesEseDia);

    // El usuario tiene que venir cargado (ver ChoferRepositorio)
    @Mapping(target = "id", source = "chofer.usuario.id")
    @Mapping(target = "ci", source = "chofer.usuario.ci")
    @Mapping(target = "nombre", source = "chofer.usuario.nombre")
    @Mapping(target = "apellido", source = "chofer.usuario.apellido")
    @Mapping(target = "viajesEseDia", source = "viajesEseDia")
    ChoferDisponibleDto aChoferDisponible(Chofer chofer, int viajesEseDia);

    default Point aPunto(CoordenadaDto dto) {
        return Coordenadas.aPunto(dto);
    }

    default CoordenadaDto aCoordenada(Point punto) {
        return Coordenadas.aDto(punto);
    }

    @Named("recortar")
    default String recortar(String valor) {
        return valor.trim();
    }

    @Named("rubro")
    default Rubro rubro(String valor) {
        return EmpresaMapper.parsearRubro(valor);
    }

    @Named("tipoCarga")
    default TipoCarga tipoCarga(String valor) {
        try {
            return TipoCarga.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.TIPO_CARGA_INVALIDO,
                "Tipo de carga invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(TipoCarga.values())
            );
        }
    }
}
