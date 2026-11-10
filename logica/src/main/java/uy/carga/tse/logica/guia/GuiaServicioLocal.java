package uy.carga.tse.logica.guia;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;

@Local
public interface GuiaServicioLocal {
    /**
     * Crea una guia de la empresa. Solo para los encargados de la empresa. El
     * vehiculo y el chofer son opcionales; si se pasan tienen que ser de la
     * empresa.
     */
    DetalleGuiaDto crearGuia(CrearGuiaDto dto);

    /**
     * Reemplaza los datos de la guia, con las mismas validaciones que el alta.
     * Solo para los encargados de la empresa de la guia, y solo antes del
     * viaje: si la fecha ya paso o el viaje ya empezo no se puede modificar.
     */
    DetalleGuiaDto modificarGuia(UUID id, ModificarGuiaDto dto);

    /**
     * Para los funcionarios, cualquier guia; para los encargados, las de sus
     * empresas; para los choferes, las que tienen asignadas.
     */
    DetalleGuiaDto obtener(UUID id);

    /**
     * Ruta esperada de la guia, con los mismos permisos que {@link #obtener}.
     *
     * @throws RecursoNoEncontradoException con RUTA_NO_ENCONTRADA si la guia
     *     es anterior a que se guardaran las rutas
     */
    RutaGuiaDto obtenerRuta(UUID id);

    /**
     * Recorrido real de la guia, con los mismos permisos que el detalle. Si el
     * viaje esta en curso, hasta ahora.
     *
     * @throws RecursoNoEncontradoException con RECORRIDO_NO_ENCONTRADO si el
     *     viaje no empezo o no hay posiciones de tracking
     */
    RecorridoGuiaDto obtenerRecorrido(UUID id);

    /**
     * Guias de la empresa. Los funcionarios ven las de cualquier empresa, los
     * encargados las de sus empresas y los choferes solo las que tienen
     * asignadas, de una empresa para la que trabajan.
     *
     * @param search texto a buscar en la matricula del vehiculo
     *     (no aplica a los choferes); vacio o null no filtra
     * @param estados nombres de EstadoGuia; vacio o null no filtra
     * @param rubros nombres de Rubro (del cliente); vacio o null no filtra
     *     (no aplica a los choferes)
     * @param tiposCarga nombres de TipoCarga; vacio o null no filtra (no
     *     aplica a los choferes)
     * @throws ValidacionNegocioException con ESTADO_GUIA_INVALIDO,
     *     RUBRO_INVALIDO o TIPO_CARGA_INVALIDO si algun valor no existe
     */
    Page<ResumenGuiaDto> listarPorEmpresa(
        UUID empresaId,
        String search,
        List<String> estados,
        List<String> rubros,
        List<String> tiposCarga,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Guias de todas las empresas, solo para los funcionarios.
     *
     * @param search texto a buscar en la matricula del vehiculo o el nombre
     *     de la empresa; vacio o null no filtra
     * @param estados nombres de EstadoGuia; vacio o null no filtra
     * @param rubros nombres de Rubro (del cliente); vacio o null no filtra
     * @param tiposCarga nombres de TipoCarga; vacio o null no filtra
     */
    Page<ResumenGuiaFuncionarioDto> listarTodas(
        String search,
        List<String> estados,
        List<String> rubros,
        List<String> tiposCarga,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Guias asignadas al chofer que llama, de cualquier empresa, con el
     * detalle completo. Si empresaId no es null, solo las de esa empresa (sin
     * chequear que trabaje para ella: solo se devuelven guias suyas). Si
     * vigentes es true, solo las que no estan finalizadas ni no realizadas; si
     * es false, solo esas; si es null, todas. Si fechaDesde (yyyy-MM-dd) no
     * es null, solo las de ese dia en adelante.
     */
    Page<DetalleGuiaDto> listarMias(
        UUID empresaId,
        Boolean vigentes,
        String fechaDesde,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Vehiculos de la empresa que se pueden asignar a una guia de esa fecha y
     * peso: con capacidad para la carga e ITV y PNC vigentes en la fecha, con
     * la cantidad de viajes que ya tienen ese dia. Solo para los encargados de
     * la empresa.
     *
     * @param fecha en formato ISO (yyyy-MM-dd)
     * @param guiaExcluida guia que se esta modificando, que no se cuenta en
     *     los viajes del dia; null al crear
     */
    List<ResumenVehiculoDto> vehiculosDisponibles(
        UUID empresaId,
        String fecha,
        BigDecimal pesoCarga,
        UUID guiaExcluida
    );

    /**
     * Choferes activos de la empresa, con la cantidad de viajes que ya tienen
     * en la fecha. Solo para los encargados de la empresa.
     *
     * @param fecha en formato ISO (yyyy-MM-dd)
     * @param guiaExcluida guia que se esta modificando, que no se cuenta en
     *     los viajes del dia; null al crear
     */
    List<ChoferDisponibleDto> choferesDisponibles(
        UUID empresaId,
        String fecha,
        UUID guiaExcluida
    );
}
