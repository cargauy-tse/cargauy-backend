package uy.carga.tse.logica.repositorios;

import jakarta.data.repository.By;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Usuario;

@Transactional
@Repository
public interface ChoferRepositorio extends CrudRepository<Chofer, UUID> {

    @Find
    Optional<Chofer> porUsuario(@By("usuario") Usuario usuario);
}
