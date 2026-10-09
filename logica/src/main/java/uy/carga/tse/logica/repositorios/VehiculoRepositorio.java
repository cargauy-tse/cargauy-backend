package uy.carga.tse.logica.repositorios;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.Vehiculo;

@Transactional
@Repository
public interface VehiculoRepositorio extends CrudRepository<Vehiculo, UUID> {

    @Find
    Page<Vehiculo> porEmpresa(
        @By("empresa_id") UUID empresaId,
        PageRequest pageRequest,
        Order<Vehiculo> orden
    );
}
