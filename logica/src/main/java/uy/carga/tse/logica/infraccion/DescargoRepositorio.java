package uy.carga.tse.logica.infraccion;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.Descargo;

@Transactional
@Repository
public interface DescargoRepositorio extends CrudRepository<Descargo, UUID> {}
