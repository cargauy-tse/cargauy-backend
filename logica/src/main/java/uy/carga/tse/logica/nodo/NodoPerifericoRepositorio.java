package uy.carga.tse.logica.nodo;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;

@Transactional
@Repository
public interface NodoPerifericoRepositorio
    extends CrudRepository<NodoPeriferico, UUID>
{
    @Query("from NodoPeriferico n")
    Page<NodoPeriferico> todos(
        PageRequest pageRequest,
        Order<NodoPeriferico> orden
    );

    @Query("from NodoPeriferico n where n.tipo = :tipo")
    Page<NodoPeriferico> porTipo(
        TipoNodoPeriferico tipo,
        PageRequest pageRequest,
        Order<NodoPeriferico> orden
    );

    @Find
    Optional<NodoPeriferico> buscar(TipoNodoPeriferico tipo, String nombre);

    /**
     * Nodos del tipo que nunca se chequearon o cuyo ultimo chequeo fue antes
     * de {@code limite}.
     */
    @Query(
        "select n.id from NodoPeriferico n where n.tipo = :tipo" +
            " and (n.ultimoChequeo is null or n.ultimoChequeo <= :limite)" +
            " order by n.ultimoChequeo nulls first"
    )
    List<UUID> vencidos(TipoNodoPeriferico tipo, Instant limite);
}
