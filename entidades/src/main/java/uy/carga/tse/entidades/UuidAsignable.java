package uy.carga.tse.entidades;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.hibernate.annotations.IdGeneratorType;

/**
 * Id UUID que genera Hibernate al insertar, salvo que ya venga asignado. Lo
 * asigna el cliente cuando crea la entidad sin conexion (ej. los eventos de
 * viaje de la app movil), para poder reenviarla sin duplicarla.
 */
@IdGeneratorType(GeneradorUuidAsignable.class)
@Retention(RUNTIME)
@Target({ FIELD, METHOD })
public @interface UuidAsignable {}
