package uy.carga.tse.logica;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.logica.api.VehiculoServicioLocal;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.mapeo.VehiculoMapper;
import uy.carga.tse.logica.repositorios.EmpresaRepositorio;
import uy.carga.tse.logica.repositorios.VehiculoRepositorio;

@Stateless
public class VehiculoServicio implements VehiculoServicioLocal {

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Override
    public DetalleVehiculoDto crearVehiculo(CrearVehiculoDto dto) {
        Empresa empresa = empresaRepositorio
            .findById(dto.empresaId())
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.EMPRESA_NO_ENCONTRADA,
                    "Empresa no encontrada: " + dto.empresaId()
                )
            );
        Vehiculo vehiculo = VehiculoMapper.aEntidad(dto);
        vehiculo.setMatricula(normalizar(vehiculo.getMatricula()));
        vehiculo.setEmpresa(empresa);
        return VehiculoMapper.aDetalle(
            vehiculoRepositorio.insert(vehiculo)
        );
    }

    @Override
    public DetalleVehiculoDto modificarVehiculo(
        UUID id,
        ModificarVehiculoDto dto
    ) {
        Vehiculo datos = VehiculoMapper.aEntidad(dto);
        Vehiculo vehiculo = buscar(id);
        vehiculo.setMatricula(normalizar(datos.getMatricula()));
        vehiculo.setMarca(datos.getMarca());
        vehiculo.setModelo(datos.getModelo());
        vehiculo.setPeso(datos.getPeso());
        vehiculo.setCapacidad(datos.getCapacidad());
        return VehiculoMapper.aDetalle(
            vehiculoRepositorio.update(vehiculo)
        );
    }

    @Override
    public void eliminarVehiculo(UUID id) {
        Vehiculo vehiculo = buscar(id);
        vehiculoRepositorio.delete(vehiculo);
    }

    @Override
    public DetalleVehiculoDto obtener(UUID id) throws RecursoNoEncontradoException {
        return VehiculoMapper.aDetalle(buscar(id));
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenVehiculoDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            vehiculoRepositorio.findAll(pageRequest, Persistencia.orden(sorts)),
            VehiculoMapper::aResumen
        );
    }

    @Override
    public Page<ResumenVehiculoDto> listarPorEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            vehiculoRepositorio.porEmpresa(
                empresaId,
                pageRequest,
                Persistencia.orden(sorts)
            ),
            VehiculoMapper::aResumen
        );
    }

    private Vehiculo buscar(UUID id) {
        return vehiculoRepositorio
            .findById(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.VEHICULO_NO_ENCONTRADO,
                    "Vehiculo no encontrado: " + id
                )
            );
    }

    private static String normalizar(String matricula) {
        return matricula.trim().toUpperCase();
    }
}
