package uy.carga.tse.logica.vehiculo;

import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;

@Transactional
@Repository
public interface PncRepositorio
    extends CrudRepository<PermisoNacionalDeCirculacion, UUID>
{
    @Find
    Optional<PermisoNacionalDeCirculacion> deVehiculo(
        @By("vehiculo") Vehiculo vehiculo
    );
}
