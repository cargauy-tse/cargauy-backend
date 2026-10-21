package uy.carga.tse.datatypes.chofer;

import jakarta.ws.rs.QueryParam;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro del listado de choferes de una empresa
 */
@Getter
@Setter
public class FiltroChoferParams {

    /** Texto de la barra de busqueda. Matchea con la cedula, nombre y apellido. */
    @QueryParam("search")
    private String search;
}
