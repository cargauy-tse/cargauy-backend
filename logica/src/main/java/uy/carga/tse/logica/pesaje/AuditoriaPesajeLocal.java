package uy.carga.tse.logica.pesaje;

import jakarta.ejb.Local;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaPesajeDto;

@Local
public interface AuditoriaPesajeLocal {
    /**
     * Corre la auditoria de pesajes ya, fuera de programa (para pruebas y
     * demos). Es la misma corrida que la programada: mueve la ultima
     * ejecucion y comparte el arriendo, asi que nunca corren las dos a la
     * vez.
     *
     * @throws uy.carga.tse.logica.comun.excepciones.ConflictoException
     *     TAREA_EN_EJECUCION si ya se esta ejecutando (programada o manual)
     * @throws uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException
     *     BALANZAS_NO_DISPONIBLE si no hay sistema de balanzas configurado o
     *     no responde
     */
    ResultadoAuditoriaPesajeDto ejecutar();
}
