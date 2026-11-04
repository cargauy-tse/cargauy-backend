package uy.carga.tse.datatypes.vehiculo;

import jakarta.ws.rs.QueryParam;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de la consulta de pesajes de un vehiculo. Llegan como texto y
 * los valida la logica, asi un valor mal formado responde 400 con un codigo de
 * error y no 404 (lo que hace JAX-RS si no puede convertir un query param).
 */
@Getter
@Setter
public class FiltroPesajesParams {

    /** Matricula del vehiculo (se ignoran mayusculas y espacios extremos). */
    @QueryParam("matricula")
    private String matricula;

    /** Primer dia del rango (yyyy-MM-dd), inclusive. */
    @QueryParam("desde")
    private String desde;

    /** Ultimo dia del rango (yyyy-MM-dd), inclusive. */
    @QueryParam("hasta")
    private String hasta;
}
