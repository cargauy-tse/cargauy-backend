package uy.carga.tse.entidades;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ITV */
@Entity
@Table(name = "inspecciones_tecnicas_vehiculares")
@Getter
@Setter
@NoArgsConstructor
public class InspeccionTecnicaVehicular extends EntidadBase {

  @Column(name = "fecha_vencimiento", nullable = false)
  private LocalDate fechaVencimiento;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "vehiculo_id", nullable = false, unique = true)
  private Vehiculo vehiculo;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "archivo_id", nullable = false, unique = true)
  private Archivo archivo;
}
