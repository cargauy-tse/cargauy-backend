package uy.carga.tse.logica.repositorios;

import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Funcionario;
import uy.carga.tse.entidades.Usuario;

@Transactional
@Repository
public interface FuncionarioRepositorio extends CrudRepository<Funcionario, UUID> {

    @Find
    Optional<Funcionario> porUsuario(@By("usuario") Usuario usuario);
}
