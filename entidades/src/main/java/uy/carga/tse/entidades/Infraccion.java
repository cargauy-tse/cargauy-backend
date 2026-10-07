package uy.carga.tse.entidades;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

@Entity
@Table(name = "infracciones")
@Getter
@Setter
@NoArgsConstructor
public class Infraccion extends EntidadBase {

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EstadoInfraccion estado;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TipoInfraccion tipo;

  // TODO: el modelo no define el tipo de la evidencia, por ahora texto libre
  @Column(columnDefinition = "text")
  private String evidencia;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "empresa_id", nullable = false)
  private Empresa empresa;

  // Nullable: hay infracciones (ej. ViajeSinGuia) que pueden no resolver un
  // vehiculo
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "vehiculo_id")
  private Vehiculo vehiculo;

  @OneToOne(mappedBy = "infraccion", cascade = CascadeType.ALL)
  private Descargo descargo;

  @OneToOne(mappedBy = "infraccion", cascade = CascadeType.ALL)
  private Resolucion resolucion;

  @OneToMany(mappedBy = "infraccion")
  private List<AuditoriaInfraccion> auditorias = new ArrayList<>();

  @OneToMany(mappedBy = "infraccion")
  private List<Notificacion> notificaciones = new ArrayList<>();
}
