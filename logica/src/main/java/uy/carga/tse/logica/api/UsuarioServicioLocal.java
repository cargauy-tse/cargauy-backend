package uy.carga.tse.logica.api;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;

@Local
public interface UsuarioServicioLocal {
    DetalleUsuarioDto crearUsuarioInterno(CrearUsuarioDto dto);

    DetalleUsuarioDto modificarUsuario(UUID id, ModificarUsuarioDto dto);

    DetalleUsuarioDto obtener(UUID id) throws RecursoNoEncontradoException;

    /** Listado paginado. La pagina empieza en 1. */
    Page<ResumenUsuarioDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );
}
