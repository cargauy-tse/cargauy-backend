package uy.carga.tse.logica.seguridad;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.EnumSet;
import java.util.Set;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.excepciones.RolInvalidoException;
import uy.carga.tse.logica.excepciones.RolNoAsignadoException;
import uy.carga.tse.logica.excepciones.RolRequeridoException;
import uy.carga.tse.logica.excepciones.UsuarioSinRolesException;
import uy.carga.tse.logica.repositorios.AdministradorRepositorio;
import uy.carga.tse.logica.repositorios.AutoridadRepositorio;
import uy.carga.tse.logica.repositorios.ChoferRepositorio;
import uy.carga.tse.logica.repositorios.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.repositorios.FuncionarioRepositorio;

/**
 * Roles de un usuario y eleccion del rol activo de una sesion. Lo comparten
 * el inicio de sesion con contrasenia y el de gub.uy.
 */
@ApplicationScoped
public class RolesUsuario {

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

    public Set<Rol> de(Usuario usuario) {
        Set<Rol> roles = EnumSet.noneOf(Rol.class);
        for (Rol rol : Rol.values()) {
            if (tiene(usuario, rol)) {
                roles.add(rol);
            }
        }
        return roles;
    }

    public boolean tiene(Usuario usuario, Rol rol) {
        return switch (rol) {
            case ADMINISTRADOR -> administradorRepositorio.porUsuario(usuario).isPresent();
            case AUTORIDAD -> autoridadRepositorio.porUsuario(usuario).isPresent();
            case CHOFER -> choferRepositorio.porUsuario(usuario).isPresent();
            case ENCARGADO_EMPRESA -> encargadoEmpresaRepositorio.porUsuario(usuario).isPresent();
            case FUNCIONARIO -> funcionarioRepositorio.porUsuario(usuario).isPresent();
        };
    }

    /**
     * Rol activo de la sesion entre los habilitados.
     *
     * @param pedido rol con el que se quiere entrar; null si no se indico,
     *               valido solo si hay un unico rol habilitado
     */
    public static Rol elegir(Set<Rol> habilitados, Rol pedido) {
        if (habilitados.isEmpty()) {
            throw new UsuarioSinRolesException();
        }
        if (pedido == null) {
            if (habilitados.size() > 1) {
                throw new RolRequeridoException(habilitados);
            }
            return habilitados.iterator().next();
        }
        if (!habilitados.contains(pedido)) {
            throw new RolNoAsignadoException(pedido);
        }
        return pedido;
    }

    /** Rol escrito por el cliente; null si no lo indico. */
    public static Rol parsear(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return Rol.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new RolInvalidoException(valor);
        }
    }
}
