package uy.carga.tse.datatypes.infraccion;

import jakarta.ws.rs.QueryParam;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Query params de filtro de la pista de auditoria. Todos opcionales. Las
 * fechas llegan como texto y las valida la logica, asi un valor mal formado
 * responde 400 con un codigo de error y no 404.
 */
@Getter
@Setter
public class FiltroAuditoriaParams {

    /** Accion registrada (ver AccionInfraccion). */
    @QueryParam("accion")
    private String accion;

    @QueryParam("empresaId")
    private UUID empresaId;

    /** Primer dia (yyyy-MM-dd), en hora de Uruguay. */
    @QueryParam("desde")
    private String desde;

    /** Ultimo dia, inclusive (yyyy-MM-dd), en hora de Uruguay. */
    @QueryParam("hasta")
    private String hasta;
}
