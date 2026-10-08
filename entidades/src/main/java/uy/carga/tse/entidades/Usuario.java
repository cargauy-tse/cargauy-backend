package uy.carga.tse.entidades;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "usuarios")
@Getter
@Setter
@NoArgsConstructor
public class Usuario extends EntidadBase {

  @Column(nullable = false, unique = true)
  private String ci;

  @Column(nullable = false)
  private String nombre;

  @Column(nullable = false)
  private String apellido;

  @Column(nullable = false, unique = true)
  private String email;

  @Column(nullable = false)
  private String contrasenia;

  @Column(name = "fecha_nacimiento", nullable = false)
  private LocalDate fechaNacimiento;
}
