package uy.carga.tse.logica.mensajeria;

import jakarta.data.Limit;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.entidades.MensajeSaliente;

/**
 * Outbox de mensajes a Kafka. Transactional (REQUIRED): el insert se suma a
 * la transaccion de quien encola.
 */
@Transactional
@Repository
public interface MensajeSalienteRepositorio
    extends CrudRepository<MensajeSaliente, UUID>
{
    /** Los mas viejos primero, para publicarlos en el orden en que se crearon. */
    @Query("from MensajeSaliente m order by m.creado, m.id")
    List<MensajeSaliente> pendientes(Limit limite);
}
