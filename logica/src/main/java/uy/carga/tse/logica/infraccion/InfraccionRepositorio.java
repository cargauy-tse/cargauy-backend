package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.InfraccionRecurrente;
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
     * PNC) y el autor del descargo y de la resolucion (eager) lo carga
     * aparte, con una consulta por cada uno. Es un unico registro, asi que
     * son pocas consultas chicas.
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
     * Lo que muestra el acta, en una sola consulta: al ser una proyeccion no
     * carga los @OneToOne inversos que conDetalle trae aparte.
     */
    @Query(
        "select new uy.carga.tse.logica.infraccion.DatosActaInfraccion(" +
            " i.id, i.tipo, i.estado, i.evidencia, i.creado," +
            " i.limiteDescargo, e.id, e.nombre, e.razonSocial, e.numero," +
            " e.direccion, v.matricula, v.marca, v.modelo," +
            " d.descripcion, d.creado, r.fundamento, r.creado)" +
            " from Infraccion i join i.empresa e left join i.vehiculo v" +
            " left join i.descargo d left join i.resolucion r" +
            " where i.id = :id"
    )
    Optional<DatosActaInfraccion> paraActa(UUID id);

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

    /**
     * Ids de las infracciones de la empresa en ese estado, de alguno de esos
     * tipos, detectadas desde esa fecha y que todavia no se contaron para
     * ninguna recurrente, de la mas vieja a la mas reciente.
     */
    @Query(
        "select i.id from Infraccion i" +
            " where i.empresa.id = :empresaId and i.tipo in :tipos" +
            " and i.estado = :estado and i.creado >= :desde" +
            " and i.infraccionRecurrente is null" +
            " order by i.creado, i.id"
    )
    List<UUID> idsSinRecurrente(
        UUID empresaId,
        Collection<TipoInfraccion> tipos,
        EstadoInfraccion estado,
        Instant desde
    );

    /**
     * Asocia las infracciones a la recurrente, salvo las que ya tengan una.
     * Incrementa la version, como cualquier otra modificacion del caso.
     *
     * @return cuantas se asociaron
     */
    @Query(
        "update Infraccion i set i.infraccionRecurrente = :recurrente," +
            " i.version = i.version + 1, i.actualizado = :ahora" +
            " where i.id in :ids and i.infraccionRecurrente is null"
    )
    int asociarARecurrente(
        InfraccionRecurrente recurrente,
        Collection<UUID> ids,
        Instant ahora
    );

    /**
     * Infracciones contadas para esas recurrentes, de la mas vieja a la mas
     * reciente.
     */
    @Query(
        "select new uy.carga.tse.logica.infraccion.InfraccionDeRecurrente(" +
            " i.infraccionRecurrente.id, i.id)" +
            " from Infraccion i" +
            " where i.infraccionRecurrente.id in :recurrenteIds" +
            " order by i.creado, i.id"
    )
    List<InfraccionDeRecurrente> deRecurrentes(Collection<UUID> recurrenteIds);
}
