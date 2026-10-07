package uy.carga.tse.entidades;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@DiscriminatorValue("INCIDENTE")
@Getter
@Setter
@NoArgsConstructor
public class EventoIncidente extends EventoViaje {

  @Column(columnDefinition = "text")
  private String descripcion;

  @OneToMany(mappedBy = "evento")
  private List<Archivo> archivos = new ArrayList<>();
}
