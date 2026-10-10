package uy.carga.tse.logica.repositorios;

import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Permiso;

@Transactional
@Repository
public interface PermisoRepositorio extends CrudRepository<Permiso, UUID> {

    @Find
    Optional<Permiso> deEmpresa(@By("empresa") Empresa empresa);
}
