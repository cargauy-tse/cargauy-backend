package uy.carga.tse.logica.guia;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;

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

    /**
     * Guias asignadas al chofer con ese id de usuario, en alguno de esos
     * estados. Si empresaId no es null, solo las de esa empresa. Sin alias en
     * el join fetch: Hibernate corre con JPQL estricto y lo rechaza.
     */
    @Query(
        "from Guia g join fetch g.chofer" +
            " where g.chofer.usuario.id = :usuarioId" +
            " and (:empresaId is null or g.empresa.id = :empresaId)" +
            " and g.estado in :estados"
    )
    Page<Guia> deChofer(
        UUID usuarioId,
        UUID empresaId,
        Collection<EstadoGuia> estados,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /**
     * Guias de la empresa asignadas al chofer con ese id de usuario, de la
     * mas reciente a la mas vieja.
     */
    @Query(
        "from Guia g join fetch g.chofer" +
            " where g.chofer.usuario.id = :usuarioId" +
            " and g.empresa.id = :empresaId" +
            " order by g.fecha desc"
    )
    List<Guia> deChoferEnEmpresa(UUID usuarioId, UUID empresaId);

    /**
     * Ids de usuario de los choferes que tienen alguna guia en la fecha, uno
     * por guia (de cualquier empresa: un chofer puede trabajar para varias).
     */
    @Query(
        "select c.usuario.id from Guia g join g.chofer c" +
            " where g.fecha = :fecha"
    )
    List<UUID> choferesConGuia(LocalDate fecha);

    /**
     * Ids de los vehiculos que tienen alguna guia en la fecha, uno por guia
     * (se repite si tiene varias).
     */
    @Query(
        "select v.id from Guia g join g.vehiculo v where g.fecha = :fecha"
    )
    List<UUID> vehiculosConGuia(LocalDate fecha);
}
