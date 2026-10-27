package uy.carga.tse.logica.dashboard;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltroDashboardParams;

@Local
public interface DashboardServicioLocal {
    /** Indicadores del dashboard con esos filtros (CU 31). */
    DashboardDto obtener(FiltroDashboardParams params);

    /** Los mismos indicadores en CSV (CU 32). */
    ArchivoCsv exportarCsv(FiltroDashboardParams params);

    /** Archivo CSV listo para descargar. */
    record ArchivoCsv(String nombre, String contenido) {}
}
