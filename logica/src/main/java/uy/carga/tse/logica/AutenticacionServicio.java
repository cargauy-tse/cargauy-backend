package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.api.AutenticacionServicioLocal;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;
import uy.carga.tse.logica.excepciones.RolInvalidoException;
import uy.carga.tse.logica.excepciones.RolNoAsignadoException;
import uy.carga.tse.logica.excepciones.RolRequeridoException;
import uy.carga.tse.logica.excepciones.RolRevocadoException;
import uy.carga.tse.logica.excepciones.UsuarioSinRolesException;
import uy.carga.tse.logica.mapeo.UsuarioMapper;
import uy.carga.tse.logica.repositorios.AdministradorRepositorio;
import uy.carga.tse.logica.repositorios.AutoridadRepositorio;
import uy.carga.tse.logica.repositorios.ChoferRepositorio;
import uy.carga.tse.logica.repositorios.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.repositorios.FuncionarioRepositorio;
import uy.carga.tse.logica.repositorios.UsuarioRepositorio;
import uy.carga.tse.logica.seguridad.HashContrasenia;
import uy.carga.tse.logica.seguridad.ServicioJwt;

@Stateless
public class AutenticacionServicio implements AutenticacionServicioLocal {

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    AdministradorRepositorio administradorRepositorio;

    @Inject
    AutoridadRepositorio autoridadRepositorio;

    @Inject
    ChoferRepositorio choferRepositorio;

    @Inject
    EncargadoEmpresaRepositorio encargadoEmpresaRepositorio;

    @Inject
    FuncionarioRepositorio funcionarioRepositorio;

    @Inject
    HashContrasenia hashContrasenia;

    @Inject
    ServicioJwt servicioJwt;

    @Override
    public DetalleSesionDto iniciarSesion(IniciarSesionDto dto) throws CredencialesInvalidasException {
        Usuario usuario = usuarioRepositorio
                .porCi(dto.ci().trim())
                .orElse(null);

        // Se verifica aunque el usuario no exista, para que el tiempo de
        // respuesta no revele si la ci esta registrada
        boolean contraseniaCorrecta = hashContrasenia.verificar(
                dto.contrasenia().toCharArray(),
                usuario == null ? null : usuario.getContrasenia());

        if (usuario == null || !contraseniaCorrecta) {
            throw new CredencialesInvalidasException();
        }

        Rol rol = elegirRol(rolesDe(usuario), dto.rol());
        return UsuarioMapper.aDetalle(servicioJwt.emitir(usuario.getId(), rol));
    }

    @Override
    public void exigirRol(UUID usuarioId, Rol rol) throws RolRevocadoException {
        Usuario usuario = usuarioRepositorio.findById(usuarioId).orElse(null);
        if (usuario == null || !tieneRol(usuario, rol)) {
            throw new RolRevocadoException(usuarioId, rol);
        }
    }

    private Rol elegirRol(Set<Rol> roles, String pedido) {
        if (roles.isEmpty()) {
            throw new UsuarioSinRolesException();
        }
        if (pedido == null || pedido.isBlank()) {
            if (roles.size() > 1) {
                throw new RolRequeridoException(roles);
            }
            return roles.iterator().next();
        }
        Rol rol;
        try {
            rol = Rol.valueOf(pedido.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new RolInvalidoException(pedido);
        }
        if (!roles.contains(rol)) {
            throw new RolNoAsignadoException(rol);
        }
        return rol;
    }

    private Set<Rol> rolesDe(Usuario usuario) {
        Set<Rol> roles = EnumSet.noneOf(Rol.class);
        for (Rol rol : Rol.values()) {
            if (tieneRol(usuario, rol)) {
                roles.add(rol);
            }
        }
        return roles;
    }

    private boolean tieneRol(Usuario usuario, Rol rol) {
        return switch (rol) {
            case ADMINISTRADOR -> administradorRepositorio.porUsuario(usuario).isPresent();
            case AUTORIDAD -> autoridadRepositorio.porUsuario(usuario).isPresent();
            case CHOFER -> choferRepositorio.porUsuario(usuario).isPresent();
            case ENCARGADO_EMPRESA -> encargadoEmpresaRepositorio.porUsuario(usuario).isPresent();
            case FUNCIONARIO -> funcionarioRepositorio.porUsuario(usuario).isPresent();
        };
    }
}
