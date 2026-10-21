package uy.carga.tse.datatypes.guia;

import jakarta.ws.rs.QueryParam;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro del listado de guias de una empresa
 */
@Getter
@Setter
public class FiltroGuiaParams {

    /**
     * Texto de la barra de busqueda. Matchea con el origen, el destino o la
     * matricula del vehiculo, sin distinguir mayusculas ni tildes.
     */
    @QueryParam("search")
    private String search;

    /**
     * Estados a incluir (INCOMPLETA, PENDIENTE, NO_REALIZADA, EN_CURSO,
     * FINALIZADA); se repite el parametro para pedir varios. Vacio: todos.
     */
    @QueryParam("estado")
    private List<String> estado = new ArrayList<>();
}
