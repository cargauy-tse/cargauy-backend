package uy.carga.tse.logica.infraccion;

import jakarta.data.repository.DataRepository;
import jakarta.data.repository.Insert;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.entidades.AuditoriaInfraccion;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.InfraccionRecurrente;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;

/**
 * Pista de auditoria de solo agregado: a proposito no extiende
 * CrudRepository, asi la aplicacion no tiene forma de modificar ni borrar un
 * registro. La base ademas lo impide con un trigger (migracion V12).
 */
@Transactional
@Repository
public interface AuditoriaInfraccionRepositorio
    extends DataRepository<AuditoriaInfraccion, UUID>
{
    @Insert
    AuditoriaInfraccion insert(AuditoriaInfraccion registro);

    /**
     * Agrega una accion a la pista de auditoria.
     *
     * @param anterior   estado antes de la accion; null si no hubo transicion
     * @param nuevo      estado despues de la accion
     * @param fundamento motivo o texto asociado (descargo, resolucion, ...)
     * @param usuario    quien actuo; null en las acciones automaticas
     */
    default AuditoriaInfraccion registrar(
        Infraccion infraccion,
        AccionInfraccion accion,
        EstadoInfraccion anterior,
        EstadoInfraccion nuevo,
        String fundamento,
        Usuario usuario,
        Instant timestamp
    ) {
        AuditoriaInfraccion registro = new AuditoriaInfraccion();
        registro.setTimestamp(timestamp);
        registro.setInfraccion(infraccion);
        registro.setAccion(accion);
        registro.setEstadoAnterior(anterior);
        registro.setEstadoNuevo(nuevo);
        registro.setFundamento(fundamento);
        registro.setUsuario(usuario);
        return insert(registro);
    }

    /**
     * Registra la creacion de una infraccion recurrente. Es una accion del
     * sistema: sin usuario y sin transicion de estado (la recurrente no tiene
     * estados).
     */
    default AuditoriaInfraccion registrarRecurrente(
        InfraccionRecurrente recurrente,
        String fundamento,
        Instant timestamp
    ) {
        AuditoriaInfraccion registro = new AuditoriaInfraccion();
        registro.setTimestamp(timestamp);
        registro.setInfraccionRecurrente(recurrente);
        registro.setAccion(AccionInfraccion.DETECCION_RECURRENTE);
        registro.setFundamento(fundamento);
        return insert(registro);
    }

    /** En orden cronologico, con el usuario que actuo (si hubo). */
    @Query(
        "select a from AuditoriaInfraccion a left join fetch a.usuario" +
            " where a.infraccion.id = :infraccionId" +
            " order by a.timestamp"
    )
    List<AuditoriaInfraccion> deInfraccion(UUID infraccionId);
}
