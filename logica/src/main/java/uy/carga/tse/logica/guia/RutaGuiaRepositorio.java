package uy.carga.tse.logica.guia;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.util.UUID;
import uy.carga.tse.entidades.RutaGuia;

/** Ruta esperada de cada guia, por id de guia. save inserta o reemplaza. */
@Transactional
@Repository
public interface RutaGuiaRepositorio extends CrudRepository<RutaGuia, UUID> {}
