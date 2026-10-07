package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Metadatos de un archivo. Los bytes se guardan fuera de la entidad,
 * identificados por el id del Archivo.
 */
@Entity
@Table(name = "archivos")
@Getter
@Setter
@NoArgsConstructor
public class Archivo extends EntidadBase {

  @Column(nullable = false)
  private String extension;

  // Tamanio en bytes
  @Column(nullable = false)
  private Long tamano;

  // Solo para archivos adjuntos a un incidente (EventoIncidente 1 - * Archivo)
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "evento_incidente_id")
  private EventoIncidente evento;
}
