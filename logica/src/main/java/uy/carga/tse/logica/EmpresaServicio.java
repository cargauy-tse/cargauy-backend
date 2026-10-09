package uy.carga.tse.logica;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.logica.api.EmpresaServicioLocal;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.mapeo.EmpresaMapper;
import uy.carga.tse.logica.repositorios.EmpresaRepositorio;

@Stateless
public class EmpresaServicio implements EmpresaServicioLocal {

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Override
    public DetalleEmpresaDto crearEmpresa(CrearEmpresaDto dto) {
        Empresa empresa = EmpresaMapper.aEntidad(dto);
        return EmpresaMapper.aDetalle(
            Persistencia.escribiendo(() -> empresaRepositorio.insert(empresa))
        );
    }

    @Override
    public DetalleEmpresaDto modificarEmpresa(
        UUID id,
        ModificarEmpresaDto dto
    ) {
        Empresa datos = EmpresaMapper.aEntidad(dto);
        Empresa empresa = buscar(id);
        empresa.setNombre(datos.getNombre());
        empresa.setRazonSocial(datos.getRazonSocial());
        empresa.setNumero(datos.getNumero());
        empresa.setDireccion(datos.getDireccion());
        empresa.setRubro(datos.getRubro());
        return EmpresaMapper.aDetalle(
            Persistencia.escribiendo(() -> empresaRepositorio.update(empresa))
        );
    }

    @Override
    public void eliminarEmpresa(UUID id) {
        Empresa empresa = buscar(id);
        Persistencia.escribiendo(() -> empresaRepositorio.delete(empresa));
    }

    @Override
    public DetalleEmpresaDto obtener(UUID id) throws RecursoNoEncontradoException {
        return EmpresaMapper.aDetalle(buscar(id));
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenEmpresaDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            empresaRepositorio.findAll(pageRequest, Persistencia.orden(sorts)),
            EmpresaMapper::aResumen
        );
    }

    private Empresa buscar(UUID id) {
        return empresaRepositorio
            .findById(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    "Empresa no encontrada: " + id
                )
            );
    }
}
