package uy.carga.tse.logica.configuracion;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.ConfiguracionSistema;

/** La configuracion es una unica fila (la crea la migracion V11). */
@Transactional
@Repository
public interface ConfiguracionRepositorio
    extends CrudRepository<ConfiguracionSistema, UUID>
{
    @Query("from ConfiguracionSistema order by id")
    List<ConfiguracionSistema> todas();

    /** La configuracion vigente; vacio si todavia no se cargo. */
    default Optional<ConfiguracionSistema> actual() {
        return todas().stream().findFirst();
    }
}
