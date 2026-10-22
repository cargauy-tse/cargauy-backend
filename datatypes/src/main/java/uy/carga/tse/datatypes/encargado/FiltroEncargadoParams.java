package uy.carga.tse.datatypes.encargado;

import jakarta.ws.rs.QueryParam;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FiltroEncargadoParams {

    @QueryParam("search")
    private String search;
}
