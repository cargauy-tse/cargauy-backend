package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Estado de una tarea periodica (ej. la auditoria de pesajes): hasta donde
 * llego y que instancia la esta corriendo. No extiende EntidadBase: se
 * identifica por el nombre de la tarea y las filas las crea la migracion.
 */
@Entity
@Table(name = "ejecuciones_tareas")
@Getter
@Setter
@NoArgsConstructor
public class EjecucionTarea {

    @Id
    @Column(length = 100)
    private String nombre;

    // Inicio de la ultima corrida que termino bien; null si nunca corrio
    @Column(name = "ultima_ejecucion")
    private Instant ultimaEjecucion;

    // Arriendo de la instancia que la esta corriendo; null si esta libre
    @Column(name = "bloqueada_hasta")
    private Instant bloqueadaHasta;
}
