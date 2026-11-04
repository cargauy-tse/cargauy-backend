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
     * Nodos (de cualquier tipo) que nunca se chequearon o cuyo ultimo chequeo
     * fue antes de {@code limite}.
     */
    @Query(
        "select n.id from NodoPeriferico n" +
            " where n.ultimoChequeo is null or n.ultimoChequeo <= :limite" +
            " order by n.ultimoChequeo nulls first"
    )
    List<UUID> vencidos(Instant limite);

    /**
     * Todos los nodos del tipo, por nombre. Lo usa el cliente de balanzas
     * para consultar los pesajes a cada uno.
     */
    @Query("from NodoPeriferico n where n.tipo = :tipo order by n.nombre")
    List<NodoPeriferico> todosDeTipo(TipoNodoPeriferico tipo);

    /**
     * Guarda hasta donde se audito el nodo de balanzas. Update puntual, para
     * no pisar el estado que guarda el monitor al mismo tiempo.
     *
     * @return 1; 0 si el nodo se borro mientras tanto
     */
    @Query(
        "update NodoPeriferico n set n.ultimaAuditoriaPesaje = :instante" +
            " where n.id = :id"
    )
    int marcarAuditoriaPesaje(UUID id, Instant instante);
}
