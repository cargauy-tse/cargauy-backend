package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.locationtech.jts.geom.Point;
import uy.carga.tse.entidades.enums.EtapaEvento;

/**
 * Jerarquia en una sola tabla: las columnas de las subclases (autogenerado,
 * peso, descripcion) son nullables.
 * <p>
 * El id lo genera la app movil, que registra los eventos sin conexion y los
 * sincroniza despues: reenviar el mismo evento no lo duplica. Los que crea el
 * sistema (ej. el fin automatico) lo reciben de Hibernate.
 */
@Entity
@Table(name = "eventos_viaje")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "tipo_evento")
@Getter
@Setter
@NoArgsConstructor
public abstract class EventoViaje extends EntidadBase {

    @Column(nullable = false)
    private Instant timestamp;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "guia_id", nullable = false)
    private Guia guia;

    // Donde ocurrio, segun el dispositivo (SRID 4326: x = longitud,
    // y = latitud). Null si no la informo o si lo creo el sistema.
    @Column(name = "ubicacion", columnDefinition = "geography(Point,4326)")
    private Point ubicacion;

    /** Momento del viaje en que se registra; de ella dependen las reglas. */
    public abstract EtapaEvento etapa();

    @Override
    public void setId(UUID id) {
        super.setId(id);
    }
}
