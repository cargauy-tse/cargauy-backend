package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.logica.AutenticacionServicio;
import uy.carga.tse.servicios.mapeo.UsuarioMapper;

@Path("/auth")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AutenticacionResource {

    @Inject
    AutenticacionServicio autenticacionServicio;

    @POST
    @Path("/login")
    public DetalleSesionDto iniciarSesion(@Valid IniciarSesionDto dto) {
        return UsuarioMapper.aDetalle(
            autenticacionServicio.iniciarSesion(
                dto.ci().trim(),
                dto.contrasenia().toCharArray()
            )
        );
    }
}
