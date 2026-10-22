package uy.carga.tse.datatypes.empresa;

import jakarta.ws.rs.QueryParam;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FiltroEmpresaParams {

    @QueryParam("search")
    private String search;

    @QueryParam("rubro")
    private List<String> rubro = new ArrayList<>();
}
