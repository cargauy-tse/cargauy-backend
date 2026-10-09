package uy.carga.tse.logica.repositorios;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.Archivo;

@Transactional
@Repository
public interface ArchivoRepositorio extends CrudRepository<Archivo, UUID> {}
