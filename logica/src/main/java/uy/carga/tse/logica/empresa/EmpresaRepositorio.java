package uy.carga.tse.logica.empresa;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.processing.SQL;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.enums.Rubro;

/**
 * El permiso es un @OneToOne inverso: se carga siempre. findById lo trae con
 * join; las consultas tienen que traerlo con join fetch para no hacer una
 * consulta extra por empresa.
 */
@Transactional
@Repository
public interface EmpresaRepositorio extends CrudRepository<Empresa, UUID> {
    /**
     * Empresas de alguno de esos rubros cuyo nombre, numero o razon social
     * contiene el patron (ver Busqueda#patron; "%" no filtra).
     */
    @Query(
        "from Empresa e left join fetch e.permiso" +
            " where e.rubro in :rubros" +
            " and (lower(e.nombre) like :patron escape '\\'" +
            " or lower(e.numero) like :patron escape '\\'" +
            " or lower(e.razonSocial) like :patron escape '\\')"
    )
    Page<Empresa> todas(
        Collection<Rubro> rubros,
        String patron,
        PageRequest pageRequest,
        Order<Empresa> orden
    );

    /**
     * Todas las empresas por nombre, sin paginar. Con soloActivas se excluyen
     * las dadas de baja.
     */
    @Query(
        "from Empresa e left join fetch e.permiso" +
            " where :soloActivas = false or e.fechaBaja is null" +
            " order by e.nombre"
    )
    List<Empresa> sinPaginar(boolean soloActivas);

    /** La empresa con ese numero (exacto), con su permiso. */
    @Query("from Empresa e left join fetch e.permiso where e.numero = :numero")
    Optional<Empresa> porNumero(String numero);

    /** Si ya hay una empresa con ese numero. */
    @Query("select count(e) > 0 from Empresa e where e.numero = :numero")
    boolean existeNumero(String numero);

    /** Si otra empresa (distinta de la indicada) ya usa ese numero. */
    @Query(
        "select count(e) > 0 from Empresa e" +
            " where e.numero = :numero and e.id <> :id"
    )
    boolean existeNumeroEnOtra(String numero, UUID id);

    /**
     * Bloquea la fila de la empresa hasta el fin de la transaccion, para
     * serializar las operaciones de una misma empresa (ej. la verificacion de
     * infracciones recurrentes). Va por SQL porque los repositorios no
     * exponen el modo de bloqueo.
     *
     * @return el id si la empresa existe; vacia si no
     */
    @SQL("select id from empresas where id = :empresaId for update")
    List<UUID> bloquear(UUID empresaId);
}
