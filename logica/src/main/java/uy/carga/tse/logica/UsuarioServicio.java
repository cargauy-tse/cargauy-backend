package uy.carga.tse.logica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Administrador;
import uy.carga.tse.entidades.Autoridad;
import uy.carga.tse.entidades.RolUsuario;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.RolInterno;
import uy.carga.tse.logica.seguridad.HashContrasenia;

@Stateless
public class UsuarioServicio extends ServicioBase<Usuario> {

    @Inject
    HashContrasenia hashContrasenia;

    public UsuarioServicio() {
        super(Usuario.class);
    }

    public Usuario crearUsuarioInterno(
        Usuario usuario,
        RolInterno rol,
        char[] contrasenia
    ) {
        usuario.setContrasenia(hashContrasenia.hashear(contrasenia));
        Usuario creado = crear(usuario);

        RolUsuario asignado = switch (rol) {
            case ADMINISTRADOR -> new Administrador();
            case AUTORIDAD -> new Autoridad();
        };
        asignado.setUsuario(creado);
        em.persist(asignado);
        em.flush();
        return creado;
    }

    public Usuario modificarUsuario(UUID id, Usuario datos) {
        Usuario usuario = obtener(id);
        usuario.setCi(datos.getCi());
        usuario.setNombre(datos.getNombre());
        usuario.setApellido(datos.getApellido());
        usuario.setEmail(datos.getEmail());
        usuario.setFechaNacimiento(datos.getFechaNacimiento());
        return actualizar(usuario);
    }

    public Optional<Usuario> buscarPorCi(String ci) {
        return em
            .createQuery(
                "select u from Usuario u where u.ci = :ci",
                Usuario.class
            )
            .setParameter("ci", ci)
            .getResultStream()
            .findFirst();
    }
}
