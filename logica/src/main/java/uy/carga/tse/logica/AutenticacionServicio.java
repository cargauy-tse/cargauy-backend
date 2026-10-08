package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import uy.carga.tse.entidades.Administrador;
import uy.carga.tse.entidades.Autoridad;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.RolInterno;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;
import uy.carga.tse.logica.seguridad.EmisorJwt;
import uy.carga.tse.logica.seguridad.HashContrasenia;
import uy.carga.tse.logica.seguridad.SesionInterna;

@Stateless
public class AutenticacionServicio {

    @PersistenceContext(unitName = "cargauyPU")
    EntityManager em;

    @Inject
    UsuarioServicio usuarioServicio;

    @Inject
    HashContrasenia hashContrasenia;

    @Inject
    EmisorJwt emisorJwt;

    public SesionInterna iniciarSesion(String ci, char[] contrasenia) {
        Usuario usuario = usuarioServicio.buscarPorCi(ci).orElse(null);

        boolean contraseniaCorrecta = hashContrasenia.verificar(
            contrasenia,
            usuario == null ? null : usuario.getContrasenia()
        );

        RolInterno rol = null;
        if (usuario != null && contraseniaCorrecta) {
            rol = rolInterno(usuario);
        }
        if (rol == null) {
            throw new CredencialesInvalidasException();
        }
        return emisorJwt.emitir(usuario.getId(), usuario.getCi(), rol);
    }

    private RolInterno rolInterno(Usuario usuario) {
        if (existe(Administrador.class, usuario)) {
            return RolInterno.ADMINISTRADOR;
        }
        if (existe(Autoridad.class, usuario)) {
            return RolInterno.AUTORIDAD;
        }
        return null;
    }

    private boolean existe(Class<?> rol, Usuario usuario) {
        return (
            em
                .createQuery(
                    "select count(r) from " +
                        rol.getSimpleName() +
                        " r where r.usuario = :usuario",
                    Long.class
                )
                .setParameter("usuario", usuario)
                .getSingleResult() > 0
        );
    }
}
