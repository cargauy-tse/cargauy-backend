package uy.carga.tse.datatypes.dashboard;

import jakarta.ws.rs.QueryParam;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro del dashboard de autoridades. Llegan como texto y
 * los valida la logica, asi un valor mal formado responde 400 con un codigo de
 * error y no 404 (lo que hace JAX-RS si no puede convertir un query param).
 */
@Getter
@Setter
public class FiltroDashboardParams {

    /** Primer dia del periodo (yyyy-MM-dd). Vacio: hace 11 meses, dia 1. */
    @QueryParam("desde")
    private String desde;

    /** Ultimo dia del periodo, inclusive (yyyy-MM-dd). Vacio: hoy. */
    @QueryParam("hasta")
    private String hasta;

    /**
     * Tipos de carga a incluir (ver TipoCarga); se repite el parametro para
     * pedir varios. Vacio: todos.
     */
    @QueryParam("tipoCarga")
    private List<String> tipoCarga = new ArrayList<>();

    /**
     * Zona de origen: centro (latitud, longitud) y radio en km. Van los tres
     * o ninguno. Si estan las dos zonas, el viaje tiene que salir de la de
     * origen y llegar a la de destino.
     */
    @QueryParam("origenLatitud")
    private String origenLatitud;

    @QueryParam("origenLongitud")
    private String origenLongitud;

    @QueryParam("origenRadioKm")
    private String origenRadioKm;

    /** Zona de destino, igual que la de origen. */
    @QueryParam("destinoLatitud")
    private String destinoLatitud;

    @QueryParam("destinoLongitud")
    private String destinoLongitud;

    @QueryParam("destinoRadioKm")
    private String destinoRadioKm;
}
