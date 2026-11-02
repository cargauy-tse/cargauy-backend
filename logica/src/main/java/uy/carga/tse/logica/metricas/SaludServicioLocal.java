package uy.carga.tse.logica.metricas;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.metricas.SaludDto;

@Local
public interface SaludServicioLocal {
    /**
     * Readiness: chequea Postgres, Mongo y Kafka con un timeout corto cada
     * uno. Nunca lanza: una dependencia que falla queda DOWN.
     */
    SaludDto verificar();
}
