package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.DataRepository;
import jakarta.data.repository.Insert;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
    // Proyeccion comun al listado y al detalle de los administradores: el
    // registro con su caso (infraccion o recurrente), empresa y usuario
    String FILA =
        "select new uy.carga.tse.logica.infraccion.FilaAuditoriaInfraccion(" +
        " a.id, a.timestamp, a.accion, a.estadoAnterior, a.estadoNuevo," +
        " i.id, i.tipo, i.estado, r.id, r.tipo," +
        " coalesce(ei.id, er.id), coalesce(ei.nombre, er.nombre)," +
        " v.matricula, u.id, u.nombre, u.apellido)" +
        " from AuditoriaInfraccion a" +
        " left join a.infraccion i left join i.empresa ei" +
        " left join i.vehiculo v" +
        " left join a.infraccionRecurrente r left join r.empresa er" +
        " left join a.usuario u";

    @Insert
    AuditoriaInfraccion insert(AuditoriaInfraccion registro);

    /**
     * Agrega una accion a la pista de auditoria.
     *
     * @param anterior   estado antes de la accion; null si no hubo transicion
     * @param nuevo    estado despues de la accion
     * @param usuario  quien actuo; null en las acciones automaticas
     */
    default AuditoriaInfraccion registrar(
        Infraccion infraccion,
        AccionInfraccion accion,
        EstadoInfraccion anterior,
        EstadoInfraccion nuevo,
        Usuario usuario,
        Instant timestamp
    ) {
        AuditoriaInfraccion registro = new AuditoriaInfraccion();
        registro.setTimestamp(timestamp);
        registro.setInfraccion(infraccion);
        registro.setAccion(accion);
        registro.setEstadoAnterior(anterior);
        registro.setEstadoNuevo(nuevo);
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
        Instant timestamp
    ) {
        AuditoriaInfraccion registro = new AuditoriaInfraccion();
        registro.setTimestamp(timestamp);
        registro.setInfraccionRecurrente(recurrente);
        registro.setAccion(AccionInfraccion.DETECCION_RECURRENTE);
        return insert(registro);
    }

    /** En orden cronologico, con el usuario que actuo (si hubo). */
    @Query(
        "select a from AuditoriaInfraccion a left join fetch a.usuario" +
            " where a.infraccion.id = :infraccionId" +
            " order by a.timestamp"
    )
    List<AuditoriaInfraccion> deInfraccion(UUID infraccionId);

    /**
     * Pista de auditoria completa, de la mas reciente a la mas vieja. La
     * accion y la empresa en null no filtran; el periodo [desde, hasta) es
     * obligatorio porque Postgres no infiere el tipo de un instante null en
     * ":x is null" (el servicio usa limites abiertos si no se filtra).
     */
    @Query(
        FILA +
            " where (:accion is null or a.accion = :accion)" +
            " and (:empresaId is null or ei.id = :empresaId" +
            " or er.id = :empresaId)" +
            " and a.timestamp >= :desde and a.timestamp < :hasta" +
            " order by a.timestamp desc, a.id"
    )
    Page<FilaAuditoriaInfraccion> listar(
        AccionInfraccion accion,
        UUID empresaId,
        Instant desde,
        Instant hasta,
        PageRequest pageRequest
    );

    @Query(FILA + " where a.id = :id")
    Optional<FilaAuditoriaInfraccion> conDetalle(UUID id);
}
