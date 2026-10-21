package uy.carga.tse.logica.tracking;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.MatriculaNoIdentificada;

@Transactional
@Repository
public interface MatriculaNoIdentificadaRepositorio
    extends CrudRepository<MatriculaNoIdentificada, UUID>
{
    @Query("from MatriculaNoIdentificada m where m.matricula = :matricula")
    Optional<MatriculaNoIdentificada> porMatricula(String matricula);
}
