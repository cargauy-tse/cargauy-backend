package uy.carga.tse.logica.usuario;

import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.processing.SQL;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EncargadoEmpresa;
import uy.carga.tse.entidades.Usuario;

@Transactional
@Repository
public interface EncargadoEmpresaRepositorio
    extends CrudRepository<EncargadoEmpresa, UUID>
{
    @Find
    Optional<EncargadoEmpresa> porUsuario(@By("usuario") Usuario usuario);

    /** Si el usuario es encargado de la empresa. */
    @Query(
        "select count(e) > 0 from EncargadoEmpresa e join e.empresas emp" +
            " where e.usuario.id = :usuarioId and emp.id = :empresaId"
    )
    boolean gestiona(UUID usuarioId, UUID empresaId);

    @Query(
        "select r.usuario.id from EncargadoEmpresa r where r.usuario.id in :usuarioIds"
    )
    List<UUID> usuariosConRol(Collection<UUID> usuarioIds);

    /** Empresas que gestiona el usuario, ordenadas por nombre. */
    @Query(
        "select emp from EncargadoEmpresa e join e.empresas emp" +
            " left join fetch emp.permiso" +
            " where e.usuario.id = :usuarioId order by emp.nombre"
    )
    List<Empresa> empresasDe(UUID usuarioId);

    /**
     * Asocia el encargado a la empresa. Va por SQL porque la coleccion
     * {@code empresas} es lazy y el repositorio usa una StatelessSession:
     * agregar la empresa a la coleccion y hacer update no escribe la tabla
     * intermedia (y con la coleccion sin cargar podria pisar las demas).
     */
    @SQL(
        "insert into encargados_empresa_empresas" +
            " (encargado_empresa_id, empresa_id)" +
            " values (:encargadoId, :empresaId)"
    )
    void asociar(UUID encargadoId, UUID empresaId);

    /** Encargados de la empresa que no estan dados de baja. */
    @Query(
        "select e from EncargadoEmpresa e join e.empresas emp" +
            " where emp.id = :empresaId and e.usuario.fechaBaja is null"
    )
    List<EncargadoEmpresa> activosDeEmpresa(UUID empresaId);
}
