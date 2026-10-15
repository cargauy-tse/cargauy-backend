package uy.carga.tse.logica.guia;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Guia;

/**
 * El detalle y el resumen leen el usuario del chofer (choferId es el id del
 * usuario): las consultas traen el chofer con join fetch. findById no lo trae
 * (es LAZY), por eso se usa conChofer.
 */
@Transactional
@Repository
public interface GuiaRepositorio extends CrudRepository<Guia, UUID> {
    @Query("from Guia g left join fetch g.chofer where g.id = :id")
    Optional<Guia> conChofer(UUID id);

    @Query(
        "from Guia g left join fetch g.chofer" +
            " where g.empresa.id = :empresaId"
    )
    Page<Guia> porEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /** Guias de la empresa asignadas al chofer con ese id de usuario. */
    @Query(
        "from Guia g join fetch g.chofer c" +
            " where g.empresa.id = :empresaId and c.usuario.id = :usuarioId"
    )
    Page<Guia> porEmpresaYChofer(
        UUID empresaId,
        UUID usuarioId,
        PageRequest pageRequest,
        Order<Guia> orden
    );
}
