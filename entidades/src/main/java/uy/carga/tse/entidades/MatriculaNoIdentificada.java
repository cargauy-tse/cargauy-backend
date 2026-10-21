package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Matricula con eventos de tracking que no corresponde a ningun Vehiculo
 * registrado. No genera infraccion (no hay empresa a quien asociarla o
 * notificar); queda aca para revision manual.
 */
@Entity
@Table(name = "matriculas_no_identificadas")
@Getter
@Setter
@NoArgsConstructor
public class MatriculaNoIdentificada extends EntidadBase {

    @Column(nullable = false, unique = true)
    private String matricula;

    @Column(name = "primera_vez_vista", nullable = false)
    private Instant primeraVezVista;

    @Column(name = "ultima_vez_vista", nullable = false)
    private Instant ultimaVezVista;

    @Column(name = "cantidad_eventos", nullable = false)
    private long cantidadEventos;

    @Column(nullable = false)
    private boolean revisada = false;
}
