package uy.carga.tse.logica.vehiculo;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.FiltroPesajesParams;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajesVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarItvDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarPncDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;

@Local
public interface VehiculoServicioLocal {
    DetalleVehiculoDto crearVehiculo(CrearVehiculoDto dto);

    DetalleVehiculoDto modificarVehiculo(UUID id, ModificarVehiculoDto dto);

    /**
     * @throws ConflictoException con VEHICULO_EN_USO si el vehiculo tiene
     *     guias o infracciones asociadas
     */
    void eliminarVehiculo(UUID id);

    DetalleVehiculoDto obtener(UUID id) throws RecursoNoEncontradoException;

    /** Listado paginado. La pagina empieza en 1. */
    Page<ResumenVehiculoDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Listado paginado de los vehiculos de la empresa. Los encargados solo
     * pueden ver los de sus empresas. Si search no es vacio, se filtra por
     * matricula ignorando mayusculas y tildes.
     */
    Page<ResumenVehiculoDto> listarPorEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Crea o reemplaza la ITV del vehiculo. Solo para los encargados de la
     * empresa del vehiculo. El archivo tiene que ser un PDF.
     */
    DetalleItvDto reemplazarItv(
        UUID vehiculoId,
        ReemplazarItvDto dto,
        ArchivoSubido archivo
    );

    /**
     * Crea o reemplaza el PNC del vehiculo. Solo para los encargados de la
     * empresa del vehiculo. El archivo tiene que ser un PDF.
     */
    DetallePncDto reemplazarPnc(
        UUID vehiculoId,
        ReemplazarPncDto dto,
        ArchivoSubido archivo
    );

    /**
     * Pesajes del vehiculo con esa matricula entre las dos fechas (dias
     * calendario en hora de Uruguay, inclusive en ambos extremos), segun los
     * nodos de balanzas que respondan. Los encargados solo pueden consultar
     * los vehiculos de sus empresas; administradores, autoridades y
     * funcionarios, cualquiera.
     *
     * @throws RecursoNoEncontradoException con VEHICULO_NO_ENCONTRADO si no
     *     hay un vehiculo con esa matricula o el caller no puede verlo
     * @throws uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException
     *     con BALANZAS_NO_DISPONIBLE si no respondio ningun nodo de balanzas
     */
    PesajesVehiculoDto pesajes(FiltroPesajesParams filtro);
}
