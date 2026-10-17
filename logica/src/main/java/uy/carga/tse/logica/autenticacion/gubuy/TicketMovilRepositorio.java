package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import uy.carga.tse.entidades.TicketLoginMovil;

@Transactional
@Repository
public interface TicketMovilRepositorio
    extends CrudRepository<TicketLoginMovil, String>
{
    /**
     * Borra el ticket y devuelve cuantas filas borro. Si dos canjes del mismo
     * ticket corren a la vez, el segundo espera el lock de la fila y borra 0:
     * solo uno lo consume.
     */
    @Query("delete from TicketLoginMovil t where t.id = :id")
    int consumir(String id);

    @Query("delete from TicketLoginMovil t where t.expira < :limite")
    int eliminarVencidos(Instant limite);
}
