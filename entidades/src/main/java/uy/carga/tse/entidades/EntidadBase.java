package uy.carga.tse.entidades;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.Hibernate;

/**
 * Superclase de todas las entidades: id UUID generado por Hibernate (columna
 * uuid en PostgreSQL) y equals/hashCode
 * compatibles con proxies lazy de Hibernate (igualdad por clase real + id).
 */
@MappedSuperclass
@Getter
public abstract class EntidadBase {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof EntidadBase otra)) {
            return false;
        }
        return (
            Hibernate.getClass(this) == Hibernate.getClass(otra) &&
            getId() != null &&
            getId().equals(otra.getId())
        );
    }

    @Override
    public final int hashCode() {
        // Constante por clase: el id puede ser null hasta el persist
        return Hibernate.getClass(this).hashCode();
    }

    @Override
    public String toString() {
        return Hibernate.getClass(this).getSimpleName() + "#" + getId();
    }
}
