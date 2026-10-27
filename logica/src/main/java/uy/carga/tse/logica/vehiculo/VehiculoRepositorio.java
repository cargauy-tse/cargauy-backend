package uy.carga.tse.logica.vehiculo;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.entidades.Vehiculo;

/**
 * ITV y PNC son @OneToOne inversos: se cargan siempre. findById los trae con
 * join; las consultas tienen que traerlos con join fetch para no hacer una
 * consulta extra por vehiculo.
 */
@Transactional
@Repository
public interface VehiculoRepositorio extends CrudRepository<Vehiculo, UUID> {
    @Query(
        "from Vehiculo v" +
            " left join fetch v.inspeccionTecnicaVehicular" +
            " left join fetch v.permisoNacionalDeCirculacion"
    )
    Page<Vehiculo> todos(PageRequest pageRequest, Order<Vehiculo> orden);

    @Query(
        "from Vehiculo v" +
            " left join fetch v.inspeccionTecnicaVehicular" +
            " left join fetch v.permisoNacionalDeCirculacion" +
            " where v.empresa.id = :empresaId" +
            " and lower(v.matricula) like :patron escape '\\'"
    )
    Page<Vehiculo> porEmpresa(
        UUID empresaId,
        String patron,
        PageRequest pageRequest,
        Order<Vehiculo> orden
    );

    /**
     * Tara, capacidad y empresa de los vehiculos con esas matriculas, para
     * auditar los pesajes. Proyeccion: no carga las entidades ni sus ITV/PNC.
     * Las matriculas que no son de ningun vehiculo no aparecen.
     */
    @Query(
        "select new uy.carga.tse.logica.vehiculo.PesoVehiculo(" +
            " v.id, v.empresa.id, v.matricula, v.peso, v.capacidad)" +
            " from Vehiculo v where v.matricula in :matriculas"
    )
    List<PesoVehiculo> pesosPorMatricula(Collection<String> matriculas);

    /** Todos los vehiculos de la empresa, con su ITV y PNC. */
    @Query(
        "from Vehiculo v" +
            " left join fetch v.inspeccionTecnicaVehicular" +
            " left join fetch v.permisoNacionalDeCirculacion" +
            " where v.matricula = :matricula"
    )
    Optional<Vehiculo> porMatricula(String matricula);

    /** Si ya hay un vehiculo con esa matricula. */
    @Query("select count(v) > 0 from Vehiculo v where v.matricula = :matricula")
    boolean existeMatricula(String matricula);

    /** Si otro vehiculo (distinto del indicado) ya usa esa matricula. */
    @Query(
        "select count(v) > 0 from Vehiculo v" +
            " where v.matricula = :matricula and v.id <> :id"
    )
    boolean existeMatriculaEnOtro(String matricula, UUID id);

    /** Todos los vehiculos de la empresa, con su ITV y PNC. */
    @Query(
        "from Vehiculo v" +
            " left join fetch v.inspeccionTecnicaVehicular" +
            " left join fetch v.permisoNacionalDeCirculacion" +
            " where v.empresa.id = :empresaId" +
            " order by v.matricula"
    )
    List<Vehiculo> todosDeEmpresa(UUID empresaId);
}
