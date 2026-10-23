package uy.carga.tse.logica.usuario;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Usuario;

@Transactional
@Repository
public interface UsuarioRepositorio extends CrudRepository<Usuario, UUID> {
    @Find
    Optional<Usuario> porCi(String ci);

    @Find
    Optional<Usuario> porEmail(String email);

    @Query(
        "from Usuario u where" +
            " (cast(function('unaccent', lower(u.ci)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.nombre)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.apellido)) as String) like :patron escape '\\')" +
            " and (:estado = 'TODOS'" +
            " or (:estado = 'ACTIVO' and u.fechaBaja is null)" +
            " or (:estado = 'BAJA' and u.fechaBaja is not null))" +
            " and (:rol = 'TODOS'" +
            " or (:rol = 'ADMINISTRADOR' and exists" +
            " (select 1 from Administrador r where r.usuario = u))" +
            " or (:rol = 'AUTORIDAD' and exists" +
            " (select 1 from Autoridad r where r.usuario = u))" +
            " or (:rol = 'CHOFER' and exists" +
            " (select 1 from Chofer r where r.usuario = u))" +
            " or (:rol = 'ENCARGADO_EMPRESA' and exists" +
            " (select 1 from EncargadoEmpresa r where r.usuario = u))" +
            " or (:rol = 'FUNCIONARIO' and exists" +
            " (select 1 from Funcionario r where r.usuario = u)))"
    )
    Page<Usuario> filtrar(
        String patron,
        String estado,
        String rol,
        PageRequest pageRequest,
        Order<Usuario> orden
    );

    /** Usuarios con rol de chofer en la empresa que no estan dados de baja. */
    @Query(
        "from Usuario u where u.fechaBaja is null" +
            " and exists (select 1 from Chofer c join c.empresas emp" +
            " where c.usuario = u and emp.id = :empresaId)" +
            " and (cast(function('unaccent', lower(u.ci)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.nombre)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.apellido)) as String) like :patron escape '\\')"
    )
    Page<Usuario> choferesDeEmpresa(
        UUID empresaId,
        String patron,
        PageRequest pageRequest,
        Order<Usuario> orden
    );

    /**
     * Usuario con rol de chofer en la empresa, si no esta dado de baja.
     */
    @Query(
        "from Usuario u where u.id = :usuarioId and u.fechaBaja is null" +
            " and exists (select 1 from Chofer c join c.empresas emp" +
            " where c.usuario = u and emp.id = :empresaId)"
    )
    Optional<Usuario> choferDeEmpresa(UUID empresaId, UUID usuarioId);

    /** Usuarios con rol de encargado de la empresa que no estan dados de baja. */
    @Query(
        "from Usuario u where u.fechaBaja is null" +
            " and exists (select 1 from EncargadoEmpresa c join c.empresas emp" +
            " where c.usuario = u and emp.id = :empresaId)" +
            " and (cast(function('unaccent', lower(u.ci)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.nombre)) as String) like :patron escape '\\'" +
            " or cast(function('unaccent', lower(u.apellido)) as String) like :patron escape '\\')"
    )
    Page<Usuario> encargadosDeEmpresa(
        UUID empresaId,
        String patron,
        PageRequest pageRequest,
        Order<Usuario> orden
    );

    /**
     * Usuario con rol de encargado de la empresa, si no esta dado de baja.
     */
    @Query(
        "from Usuario u where u.id = :usuarioId and u.fechaBaja is null" +
            " and exists (select 1 from EncargadoEmpresa c join c.empresas emp" +
            " where c.usuario = u and emp.id = :empresaId)"
    )
    Optional<Usuario> encargadoDeEmpresa(UUID empresaId, UUID usuarioId);
}
