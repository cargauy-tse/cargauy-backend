package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;

/**
 * Registro de la pista de auditoria de una infraccion. Es de solo agregado:
 * Hibernate no la actualiza nunca (@Immutable) y en la base un trigger
 * rechaza cualquier UPDATE o DELETE (ver migracion V12).
 */
@Entity
@Immutable
@Table(name = "auditorias_infraccion")
@Getter
@Setter
@NoArgsConstructor
public class AuditoriaInfraccion extends EntidadBase {

    @Column(nullable = false, updatable = false)
    private Instant timestamp;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AccionInfraccion accion;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_anterior", updatable = false)
    private EstadoInfraccion estadoAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_nuevo", updatable = false)
    private EstadoInfraccion estadoNuevo;

    @Column(columnDefinition = "text", updatable = false)
    private String fundamento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "infraccion_id", nullable = false, updatable = false)
    private Infraccion infraccion;

    // Nullable: las acciones automaticas del sistema no tienen usuario
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", updatable = false)
    private Usuario usuario;
}
