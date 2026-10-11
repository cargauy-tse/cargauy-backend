package uy.carga.tse.logica.vehiculo;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;

@Local
public interface VehiculoServicioLocal {
    DetalleVehiculoDto crearVehiculo(CrearVehiculoDto dto);

    DetalleVehiculoDto modificarVehiculo(UUID id, ModificarVehiculoDto dto);

    void eliminarVehiculo(UUID id);

    DetalleVehiculoDto obtener(UUID id) throws RecursoNoEncontradoException;

    /** Listado paginado. La pagina empieza en 1. */
    Page<ResumenVehiculoDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    Page<ResumenVehiculoDto> listarPorEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );
}
