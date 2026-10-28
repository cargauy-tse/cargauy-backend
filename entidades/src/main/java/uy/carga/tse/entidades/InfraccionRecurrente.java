package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;

@Entity
@Table(name = "infracciones_recurrentes")
@Getter
@Setter
@NoArgsConstructor
public class InfraccionRecurrente extends EntidadBase {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoInfraccionRecurrente tipo;

    @Column(nullable = false)
    private Instant fecha;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "empresa_id", nullable = false)
    private Empresa empresa;

    @OneToMany(mappedBy = "infraccionRecurrente")
    private List<Infraccion> infracciones = new ArrayList<>();
}
