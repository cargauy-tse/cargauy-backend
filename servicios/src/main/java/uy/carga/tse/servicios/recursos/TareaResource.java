package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaPesajeDto;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaTrackingDto;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.pesaje.AuditoriaPesajeLocal;
import uy.carga.tse.logica.tracking.AuditoriaTrackingJobLocal;

/**
 * Corre a mano las auditorias programadas, para pruebas y demos. Cada una es
 * la misma corrida que la programada y comparten el arriendo: si ya se esta
 * ejecutando responde 409 TAREA_EN_EJECUCION, y si arranca la programada
 * mientras corre la manual, la programada no hace nada. Responden cuando
 * termina la corrida, con su resumen.
 */
@RolesAllowed(Roles.ADMINISTRADOR)
@Path("/tareas")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class TareaResource {

    @Inject
    AuditoriaTrackingJobLocal auditoriaTracking;

    @Inject
    AuditoriaPesajeLocal auditoriaPesaje;

    @POST
    @Path("/auditoria-tracking")
    public ResultadoAuditoriaTrackingDto auditarTracking() {
        return auditoriaTracking.ejecutar();
    }

    /** 503 BALANZAS_NO_DISPONIBLE si no hay sistema de balanzas o no responde. */
    @POST
    @Path("/auditoria-pesaje")
    public ResultadoAuditoriaPesajeDto auditarPesaje() {
        return auditoriaPesaje.ejecutar();
    }
}
