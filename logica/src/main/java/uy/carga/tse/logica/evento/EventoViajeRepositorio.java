package uy.carga.tse.logica.evento;

import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.enums.EstadoGuia;

/**
 * EventoViajeMapper#aDetalle solo lee el id de la guia, asi que no hace falta
 * traerla con join fetch.
 */
@Transactional
@Repository
public interface EventoViajeRepositorio
    extends CrudRepository<EventoViaje, UUID>
{
    /**
     * Los eventos de la guia en orden cronologico, segun el dispositivo; a
     * igual timestamp, en orden de llegada.
     */
    @Query(
        "from EventoViaje e where e.guia.id = :guiaId" +
            " order by e.timestamp, e.creado"
    )
    List<EventoViaje> deGuia(UUID guiaId);

    /** El fin del viaje de la guia, si ya se registro (hay uno solo). */
    @Query("from EventoFin e where e.guia.id = :guiaId")
    Optional<EventoFin> fin(UUID guiaId);

    /**
     * Guias en ese estado cuyo viaje empezo antes del limite (para el fin
     * automatico, con estado EN_CURSO).
     */
    @Query(
        "select e.guia.id from EventoInicio e" +
            " where e.guia.estado = :estado and e.timestamp < :limite"
    )
    List<UUID> guiasIniciadasAntesDe(EstadoGuia estado, Instant limite);
}
