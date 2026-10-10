package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.api.UsuarioGubUyServicioLocal;
import uy.carga.tse.logica.repositorios.AdministradorRepositorio;
import uy.carga.tse.logica.repositorios.AutoridadRepositorio;
import uy.carga.tse.logica.repositorios.ChoferRepositorio;
import uy.carga.tse.logica.repositorios.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.repositorios.FuncionarioRepositorio;
import uy.carga.tse.logica.repositorios.UsuarioRepositorio;

@Stateless
public class UsuarioGubUyServicio implements UsuarioGubUyServicioLocal {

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

    @Override
    public Optional<Cuenta> buscarPorCi(String ci) {
        return usuarioRepositorio
            .porCi(ci.trim())
            .map(usuario -> new Cuenta(usuario.getId(), rolesDe(usuario)));
    }

    @Override
    public Cuenta registrar(NuevoUsuario datos) {
        Usuario usuario = new Usuario();
        usuario.setCi(datos.ci().trim());
        usuario.setNombre(datos.nombre());
        usuario.setApellido(datos.apellido());
        usuario.setEmail(datos.email());
        usuario.setFechaNacimiento(datos.fechaNacimiento());
        // sin contrasenia: se autentica solo con gub.uy (migracion V3)
        Usuario creado = Persistencia.escribiendo(() ->
            usuarioRepositorio.insert(usuario)
        );
        return new Cuenta(creado.getId(), Set.of());
    }

    // Misma resolucion de roles que AutenticacionServicio.rolesDe
    private Set<Rol> rolesDe(Usuario usuario) {
        Set<Rol> roles = EnumSet.noneOf(Rol.class);
        if (administradorRepositorio.porUsuario(usuario).isPresent()) {
            roles.add(Rol.ADMINISTRADOR);
        }
        if (autoridadRepositorio.porUsuario(usuario).isPresent()) {
            roles.add(Rol.AUTORIDAD);
        }
        if (choferRepositorio.porUsuario(usuario).isPresent()) {
            roles.add(Rol.CHOFER);
        }
        if (encargadoEmpresaRepositorio.porUsuario(usuario).isPresent()) {
            roles.add(Rol.ENCARGADO_EMPRESA);
        }
        if (funcionarioRepositorio.porUsuario(usuario).isPresent()) {
            roles.add(Rol.FUNCIONARIO);
        }
        return roles;
    }
}
