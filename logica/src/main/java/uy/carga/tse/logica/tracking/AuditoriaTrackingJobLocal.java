package uy.carga.tse.logica.tracking;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaTrackingDto;

@Local
public interface AuditoriaTrackingJobLocal {
    /**
     * Corre la auditoria de tracking ya, fuera de programa (para pruebas y
     * demos). Es la misma corrida que la programada: mueve la ultima
     * ejecucion y comparte el arriendo, asi que nunca corren las dos a la
     * vez.
     *
     * @throws uy.carga.tse.logica.comun.excepciones.ConflictoException
     *     TAREA_EN_EJECUCION si ya se esta ejecutando (programada o manual)
     */
    ResultadoAuditoriaTrackingDto ejecutar();
}
