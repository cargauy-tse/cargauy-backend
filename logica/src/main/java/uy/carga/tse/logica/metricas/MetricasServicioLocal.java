package uy.carga.tse.logica.metricas;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.metricas.MetricasDto;

@Local
public interface MetricasServicioLocal {
    /** Las de esta instancia de la logica y las de cada instancia de ingesta. */
    MetricasDto obtener();
}
