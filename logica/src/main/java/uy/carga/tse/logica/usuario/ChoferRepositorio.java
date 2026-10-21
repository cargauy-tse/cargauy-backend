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
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Usuario;

@Transactional
@Repository
public interface ChoferRepositorio extends CrudRepository<Chofer, UUID> {
    @Find
    Optional<Chofer> porUsuario(@By("usuario") Usuario usuario);

    @Query(
        "select r.usuario.id from Chofer r where r.usuario.id in :usuarioIds"
    )
    List<UUID> usuariosConRol(Collection<UUID> usuarioIds);

    /** Chofer del usuario, solo si trabaja para la empresa. */
    @Query(
        "select c from Chofer c join c.empresas emp" +
            " where c.usuario.id = :usuarioId and emp.id = :empresaId"
    )
    Optional<Chofer> deEmpresa(UUID usuarioId, UUID empresaId);

    /**
     * Empresas no dadas de baja para las que trabaja el usuario, ordenadas por
     * nombre.
     */
    @Query(
        "select emp from Chofer c join c.empresas emp" +
            " left join fetch emp.permiso" +
            " where c.usuario.id = :usuarioId and emp.fechaBaja is null" +
            " order by emp.nombre"
    )
    List<Empresa> empresasDe(UUID usuarioId);

    /**
     * Choferes de la empresa que no estan dados de baja, con el usuario
     * cargado.
     */
    @Query(
        "select c from Chofer c join fetch c.usuario join c.empresas emp" +
            " where emp.id = :empresaId and c.usuario.fechaBaja is null" +
            " order by c.usuario.apellido, c.usuario.nombre"
    )
    List<Chofer> activosDeEmpresa(UUID empresaId);

    /**
     * Asocia el chofer a la empresa. Va por SQL por la misma razon que
     * {@code EncargadoEmpresaRepositorio.asociar}: la coleccion {@code empresas}
     * es lazy y el repositorio usa una StatelessSession.
     */
    @SQL(
        "insert into choferes_empresas (chofer_id, empresa_id)" +
            " values (:choferId, :empresaId)"
    )
    void asociar(UUID choferId, UUID empresaId);
}
