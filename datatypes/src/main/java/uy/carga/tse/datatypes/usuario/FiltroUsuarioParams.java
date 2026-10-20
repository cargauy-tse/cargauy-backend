package uy.carga.tse.datatypes.usuario;

import jakarta.ws.rs.QueryParam;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro del listado de usuarios
 */
@Getter
@Setter
public class FiltroUsuarioParams {

    /** Texto de la barra de busqueda. Matchea con la cedula, nombre y apellido. */
    @QueryParam("search")
    private String search;

    /** ACTIVO o BAJA. Sin valor, trae ambos. */
    @QueryParam("estado")
    private EstadoUsuario estado;

    /** Nombre de un rol del sistema. Sin valor, trae todos. */
    @QueryParam("rol")
    private String rol;
}
