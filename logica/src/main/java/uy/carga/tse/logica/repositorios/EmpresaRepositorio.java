package uy.carga.tse.logica.repositorios;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.Empresa;

@Transactional
@Repository
public interface EmpresaRepositorio extends CrudRepository<Empresa, UUID> {}
