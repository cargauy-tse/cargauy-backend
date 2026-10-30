package uy.carga.tse.logica.empresa;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Permiso;

@Transactional
@Repository
public interface PermisoRepositorio extends CrudRepository<Permiso, UUID> {
    /** Permisos de la empresa, del que vence ultimo al que vence primero. */
    @Query(
        "from Permiso p where p.empresa.id = :empresaId" +
            " order by p.fechaVencimiento desc, p.creado desc"
    )
    List<Permiso> porEmpresa(UUID empresaId);

    /** El permiso, si es de esa empresa. */
    @Query("from Permiso p where p.id = :id and p.empresa.id = :empresaId")
    Optional<Permiso> deEmpresa(UUID id, UUID empresaId);
}
