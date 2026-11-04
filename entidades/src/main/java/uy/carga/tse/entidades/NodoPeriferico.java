package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;

/**
 * Nodo periferico registrado por un administrador, con la URL de su API de
 * control y el ultimo estado que informo.
 */
@Entity
@Table(
    name = "nodos_perifericos",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_nodos_perifericos_tipo_nombre",
        columnNames = { "tipo", "nombre" }
    )
)
@Getter
@Setter
@NoArgsConstructor
public class NodoPeriferico extends EntidadBase {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoNodoPeriferico tipo;

    // En los de tracking, igual al campo proveedor de sus eventos. En los de
    // balanzas identifica la balanza en la evidencia de las infracciones
    @Column(nullable = false, length = 100)
    private String nombre;

    @Column(name = "url_api", nullable = false, length = 500)
    private String urlApi;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoNodoPeriferico estado = EstadoNodoPeriferico.DESCONOCIDO;

    @Column(name = "ultimo_chequeo")
    private Instant ultimoChequeo;

    // Motivo de la ultima falla o inconsistencia; null si la ultima consulta
    // salio bien
    @Column(name = "ultimo_error", length = 500)
    private String ultimoError;

    // Solo en los de balanzas: inicio de la ultima auditoria de pesajes en la
    // que respondio (ver AuditoriaPesaje); null si nunca se audito
    @Column(name = "ultima_auditoria_pesaje")
    private Instant ultimaAuditoriaPesaje;
}
