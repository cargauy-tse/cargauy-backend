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

@Entity
@Table(name = "permisos_nacionales_circulacion")
@Getter
@Setter
@NoArgsConstructor
public class PermisoNacionalDeCirculacion extends EntidadBase {

  @Column(nullable = false)
  private String numero;

  @Column(name = "fecha_vencimiento", nullable = false)
  private LocalDate fechaVencimiento;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "vehiculo_id", nullable = false, unique = true)
  private Vehiculo vehiculo;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "archivo_id", nullable = false, unique = true)
  private Archivo archivo;
}
