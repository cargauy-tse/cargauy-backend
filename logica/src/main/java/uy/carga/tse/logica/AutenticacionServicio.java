package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.api.AutenticacionServicioLocal;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;
import uy.carga.tse.logica.excepciones.RolRevocadoException;
import uy.carga.tse.logica.mapeo.UsuarioMapper;
import uy.carga.tse.logica.repositorios.UsuarioRepositorio;
import uy.carga.tse.logica.seguridad.HashContrasenia;
import uy.carga.tse.logica.seguridad.RolesUsuario;
import uy.carga.tse.logica.seguridad.ServicioJwt;

@Stateless
public class AutenticacionServicio implements AutenticacionServicioLocal {

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    RolesUsuario roles;

    @Inject
    HashContrasenia hashContrasenia;

    @Inject
    ServicioJwt servicioJwt;

    @Override
    public DetalleSesionDto iniciarSesion(IniciarSesionDto dto) throws CredencialesInvalidasException {
        Rol pedido = RolesUsuario.parsear(dto.rol());
        Usuario usuario = usuarioRepositorio
                .porCi(Cedula.normalizar(dto.ci()))
                .orElse(null);

        // Se verifica aunque el usuario no exista, para que el tiempo de
        // respuesta no revele si la ci esta registrada
        boolean contraseniaCorrecta = hashContrasenia.verificar(
                dto.contrasenia().toCharArray(),
                usuario == null ? null : usuario.getContrasenia());

        if (usuario == null || !contraseniaCorrecta) {
            throw new CredencialesInvalidasException();
        }

        Rol rol = RolesUsuario.elegir(roles.de(usuario), pedido);
        return UsuarioMapper.aDetalle(servicioJwt.emitir(usuario.getId(), rol));
    }

    @Override
    public Optional<Cuenta> cuentaPorCi(String ci) {
        return usuarioRepositorio
            .porCi(Cedula.normalizar(ci))
            .map(usuario -> new Cuenta(usuario.getId(), roles.de(usuario)));
    }

    @Override
    public void exigirRol(UUID usuarioId, Rol rol) throws RolRevocadoException {
        Usuario usuario = usuarioRepositorio.findById(usuarioId).orElse(null);
        if (usuario == null || !roles.tiene(usuario, rol)) {
            throw new RolRevocadoException(usuarioId, rol);
        }
    }
}
