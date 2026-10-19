package uy.carga.tse.logica.comun;

import jakarta.data.repository.DataRepository;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.Optional;
import uy.carga.tse.entidades.EjecucionTarea;

/**
 * Estado de las tareas periodicas. Con varias instancias del nucleo (AC06)
 * cada una programa la tarea, pero solo la corre la que toma el arriendo:
 * {@link #tomar} es un update condicional, atomico en la base. El instante de
 * vencimiento del arriendo hace de testigo para liberarlo: si la corrida tardo
 * mas que el arriendo y otra instancia ya lo tomo, no se le pisa.
 */
@Transactional
@Repository
public interface EjecucionTareaRepositorio
    extends DataRepository<EjecucionTarea, String>
{
    @Find
    Optional<EjecucionTarea> porNombre(String nombre);

    /**
     * Toma el arriendo de la tarea hasta {@code hasta} si esta libre o vencio.
     *
     * @return 1 si se tomo; 0 si otra instancia la esta corriendo (o la tarea
     *         no existe)
     */
    @Query(
        "update EjecucionTarea e set e.bloqueadaHasta = :hasta" +
            " where e.nombre = :nombre" +
            " and (e.bloqueadaHasta is null or e.bloqueadaHasta < :ahora)"
    )
    int tomar(String nombre, Instant ahora, Instant hasta);

    /** Corrida completa: guarda su inicio y libera el arriendo. */
    @Query(
        "update EjecucionTarea e" +
            " set e.ultimaEjecucion = :inicio, e.bloqueadaHasta = null" +
            " where e.nombre = :nombre and e.bloqueadaHasta = :arriendo"
    )
    int finalizar(String nombre, Instant inicio, Instant arriendo);

    /** Corrida fallida: libera el arriendo sin mover la ultima ejecucion. */
    @Query(
        "update EjecucionTarea e set e.bloqueadaHasta = null" +
            " where e.nombre = :nombre and e.bloqueadaHasta = :arriendo"
    )
    int liberar(String nombre, Instant arriendo);
}
