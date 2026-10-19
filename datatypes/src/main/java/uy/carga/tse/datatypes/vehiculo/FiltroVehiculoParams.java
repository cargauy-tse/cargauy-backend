package uy.carga.tse.datatypes.vehiculo;

import jakarta.ws.rs.QueryParam;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro del listado de vehiculos
 */
@Getter
@Setter
public class FiltroVehiculoParams {

    /** Texto de la barra de busqueda. Matchea con la matricula. */
    @QueryParam("search")
    private String search;
}
