package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "resoluciones")
@Getter
@Setter
@NoArgsConstructor
public class Resolucion extends EntidadBase {

    @Column(nullable = false, columnDefinition = "text")
    private String fundamento;

    @Column(nullable = false)
    private LocalDate fecha;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "infraccion_id", nullable = false, unique = true)
    private Infraccion infraccion;

    // El funcionario que resolvio. Nullable: los registros anteriores a V26 sin
    // auditoria no lo tienen. Eager porque los repositorios usan una
    // StatelessSession (un proxy lazy no se puede inicializar despues) y el
    // JPQL estricto no permite traerlo con join fetch desde la infraccion
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "autor_id")
    private Usuario autor;
}
