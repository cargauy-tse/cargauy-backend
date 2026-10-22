package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

/**
 * Perfil del usuario de la sesion, para la pagina de perfil de los dos fronts
 * web. A diferencia de /usuarios/{id} (solo administradores), cualquier rol
 * puede ver el suyo; el usuario sale del token, no de la URL.
 */
@Path("/perfil")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({
    Roles.ADMINISTRADOR,
    Roles.AUTORIDAD,
    Roles.FUNCIONARIO,
    Roles.ENCARGADO_EMPRESA,
    Roles.CHOFER,
})
public class PerfilResource {

    @Inject
    UsuarioServicioLocal usuarioServicio;

    @GET
    public DetalleUsuarioDto obtener() {
        return usuarioServicio.obtenerPerfil();
    }
}
