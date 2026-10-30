package uy.carga.tse.logica.tracking;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public record PosicionTracking(
    Instant timestamp,
    double longitud,
    double latitud
) {
    public Map<String, Object> aEvidencia(String matricula) {
        Map<String, Object> ubicacion = new LinkedHashMap<>();
        ubicacion.put("latitud", latitud);
        ubicacion.put("longitud", longitud);
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("matricula", matricula);
        datos.put("timestamp", timestamp.toString());
        datos.put("ubicacion", ubicacion);
        return datos;
    }
}
