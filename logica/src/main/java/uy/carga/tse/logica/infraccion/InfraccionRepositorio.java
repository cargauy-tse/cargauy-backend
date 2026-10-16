package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

@Transactional
@Repository
public interface InfraccionRepositorio
    extends CrudRepository<Infraccion, UUID>
{
    /** Solo el id: no carga la entidad ni sus @OneToOne inversos. */
    @Query("select i.id from Infraccion i where i.claveHecho = :claveHecho")
    Optional<UUID> idPorClaveHecho(String claveHecho);

    /**
     * Con todo lo que lee InfraccionMapper#aDetalle: empresa, vehiculo,
     * descargo y resolucion. Sin alias en los join fetch: Hibernate corre con
     * JPQL estricto y los rechaza ("aliased fetch join"), asi que lo que
     * cuelga de la empresa y del vehiculo (@OneToOne inversos: permiso, ITV y
     * PNC) lo carga aparte, con una consulta por cada uno. Es un unico
     * registro, asi que son tres consultas chicas.
     */
    @Query(
        "select i from Infraccion i" +
            " join fetch i.empresa" +
            " left join fetch i.vehiculo" +
            " left join fetch i.descargo" +
            " left join fetch i.resolucion" +
            " where i.id = :id"
    )
    Optional<Infraccion> conDetalle(UUID id);

    /**
     * Bandeja de los funcionarios, de la mas reciente a la mas vieja. Los
     * filtros en null no filtran.
     */
    @Query(
        "select new uy.carga.tse.logica.infraccion.FilaInfraccion(" +
            " i.id, i.tipo, i.estado, e.id, e.nombre, v.id, v.matricula," +
            " i.creado, i.limiteDescargo)" +
            " from Infraccion i join i.empresa e left join i.vehiculo v" +
            " where (:estado is null or i.estado = :estado)" +
            " and (:tipo is null or i.tipo = :tipo)" +
            " and (:empresaId is null or e.id = :empresaId)" +
            " order by i.creado desc, i.id"
    )
    Page<FilaInfraccion> bandeja(
        EstadoInfraccion estado,
        TipoInfraccion tipo,
        UUID empresaId,
        PageRequest pageRequest
    );

    /** Infracciones de la empresa, de la mas reciente a la mas vieja. */
    @Query(
        "select new uy.carga.tse.logica.infraccion.FilaInfraccion(" +
            " i.id, i.tipo, i.estado, e.id, e.nombre, v.id, v.matricula," +
            " i.creado, i.limiteDescargo)" +
            " from Infraccion i join i.empresa e left join i.vehiculo v" +
            " where e.id = :empresaId" +
            " order by i.creado desc, i.id"
    )
    Page<FilaInfraccion> deEmpresa(UUID empresaId, PageRequest pageRequest);
}
