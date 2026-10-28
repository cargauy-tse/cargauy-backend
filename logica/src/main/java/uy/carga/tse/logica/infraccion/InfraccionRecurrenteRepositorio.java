package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.InfraccionRecurrente;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;

@Transactional
@Repository
public interface InfraccionRecurrenteRepositorio
    extends CrudRepository<InfraccionRecurrente, UUID>
{
    @Query(
        "select new uy.carga.tse.logica.infraccion.FilaInfraccionRecurrente(" +
            " r.id, r.tipo, e.id, e.nombre, r.fecha)" +
            " from InfraccionRecurrente r join r.empresa e" +
            " where (:tipo is null or r.tipo = :tipo)" +
            " and (:empresaId is null or e.id = :empresaId)" +
            " order by r.fecha desc, r.id"
    )
    Page<FilaInfraccionRecurrente> listado(
        TipoInfraccionRecurrente tipo,
        UUID empresaId,
        PageRequest pageRequest
    );
}
