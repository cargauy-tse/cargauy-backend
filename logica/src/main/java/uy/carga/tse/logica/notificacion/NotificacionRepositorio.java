package uy.carga.tse.logica.notificacion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Notificacion;

@Transactional
@Repository
public interface NotificacionRepositorio
    extends CrudRepository<Notificacion, UUID>
{
    /** Notificaciones del usuario encargado, de la mas nueva a la mas vieja. */
    @Query(
        "select new uy.carga.tse.logica.notificacion.FilaNotificacion(" +
            " n.id, i.id, i.tipo, e.id, e.nombre, n.timestamp, n.leida)" +
            " from Notificacion n join n.infraccion i join i.empresa e" +
            " where n.encargado.usuario.id = :usuarioId" +
            " and (:soloNoLeidas = false or n.leida = false)" +
            " order by n.timestamp desc, n.id"
    )
    Page<FilaNotificacion> deUsuario(
        UUID usuarioId,
        boolean soloNoLeidas,
        PageRequest pageRequest
    );

    @Query(
        "select count(n) from Notificacion n" +
            " where n.encargado.usuario.id = :usuarioId and n.leida = false"
    )
    long noLeidas(UUID usuarioId);

    /** La notificacion, solo si es del usuario. */
    @Query(
        "select n from Notificacion n" +
            " where n.id = :id and n.encargado.usuario.id = :usuarioId"
    )
    Optional<Notificacion> delUsuario(UUID id, UUID usuarioId);

    @Query(
        "update Notificacion n set n.leida = true" +
            " where n.leida = false and n.encargado.id in" +
            " (select e.id from EncargadoEmpresa e" +
            " where e.usuario.id = :usuarioId)"
    )
    int marcarTodasLeidas(UUID usuarioId);
}
