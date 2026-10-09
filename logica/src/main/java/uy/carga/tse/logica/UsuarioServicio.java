package uy.carga.tse.logica;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.Administrador;
import uy.carga.tse.entidades.Autoridad;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.RolInterno;
import uy.carga.tse.logica.api.UsuarioServicioLocal;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.mapeo.UsuarioMapper;
import uy.carga.tse.logica.repositorios.AdministradorRepositorio;
import uy.carga.tse.logica.repositorios.AutoridadRepositorio;
import uy.carga.tse.logica.repositorios.UsuarioRepositorio;
import uy.carga.tse.logica.seguridad.HashContrasenia;

@Stateless
public class UsuarioServicio implements UsuarioServicioLocal {

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    AdministradorRepositorio administradorRepositorio;

    @Inject
    AutoridadRepositorio autoridadRepositorio;

    @Inject
    HashContrasenia hashContrasenia;

    @Override
    public DetalleUsuarioDto crearUsuarioInterno(CrearUsuarioDto dto) {
        RolInterno rol = UsuarioMapper.aRol(dto);
        Usuario usuario = UsuarioMapper.aEntidad(dto);
        usuario.setContrasenia(
            hashContrasenia.hashear(dto.contrasenia().toCharArray())
        );
        Usuario creado = Persistencia.escribiendo(() -> {
            Usuario insertado = usuarioRepositorio.insert(usuario);
            asignarRol(insertado, rol);
            return insertado;
        });
        return UsuarioMapper.aDetalle(creado);
    }

    @Override
    public DetalleUsuarioDto modificarUsuario(
        UUID id,
        ModificarUsuarioDto dto
    ) {
        Usuario datos = UsuarioMapper.aEntidad(dto);
        Usuario usuario = buscar(id);
        usuario.setCi(datos.getCi());
        usuario.setNombre(datos.getNombre());
        usuario.setApellido(datos.getApellido());
        usuario.setEmail(datos.getEmail());
        usuario.setFechaNacimiento(datos.getFechaNacimiento());
        return UsuarioMapper.aDetalle(
            Persistencia.escribiendo(() -> usuarioRepositorio.update(usuario))
        );
    }

    @Override
    public DetalleUsuarioDto obtener(UUID id) throws RecursoNoEncontradoException {
        return UsuarioMapper.aDetalle(buscar(id));
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenUsuarioDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            usuarioRepositorio.findAll(pageRequest, Persistencia.orden(sorts)),
            UsuarioMapper::aResumen
        );
    }

    private void asignarRol(Usuario usuario, RolInterno rol) {
        switch (rol) {
            case ADMINISTRADOR -> {
                Administrador administrador = new Administrador();
                administrador.setUsuario(usuario);
                administradorRepositorio.insert(administrador);
            }
            case AUTORIDAD -> {
                Autoridad autoridad = new Autoridad();
                autoridad.setUsuario(usuario);
                autoridadRepositorio.insert(autoridad);
            }
        }
    }

    private Usuario buscar(UUID id) {
        return usuarioRepositorio
            .findById(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    "Usuario no encontrado: " + id
                )
            );
    }
}
