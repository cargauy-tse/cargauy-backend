package uy.carga.tse.logica.api;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;

@Local
public interface EmpresaServicioLocal {
    DetalleEmpresaDto crearEmpresa(CrearEmpresaDto dto);

    DetalleEmpresaDto modificarEmpresa(UUID id, ModificarEmpresaDto dto);

    void eliminarEmpresa(UUID id);

    DetalleEmpresaDto obtener(UUID id) throws RecursoNoEncontradoException;

    /** Listado paginado. La pagina empieza en 1. */
    Page<ResumenEmpresaDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );
}
