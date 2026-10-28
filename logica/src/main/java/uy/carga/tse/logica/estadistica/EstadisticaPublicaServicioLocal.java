package uy.carga.tse.logica.estadistica;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.publico.EstadisticasPublicasDto;

@Local
public interface EstadisticaPublicaServicioLocal {
    /**
     * Informacion publica agregada (caso de uso "Ver listado de datos
     * publicos"). No requiere sesion: cada celda publicada incluye datos de al
     * menos {@link EstadisticaPublicaServicio#UMBRAL_EMPRESAS} empresas.
     */
    EstadisticasPublicasDto obtener();
}
