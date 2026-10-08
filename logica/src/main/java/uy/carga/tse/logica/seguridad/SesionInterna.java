package uy.carga.tse.logica.seguridad;

import java.time.Instant;

public record SesionInterna(String token, Instant expiraEn) {
    @Override
    public String toString() {
        return "SesionInterna[expiraEn=" + expiraEn + "]";
    }
}
