/**
 * Capa logica. Los session beans ({@code *Servicio}) reciben y devuelven
 * DTOs y se exponen mediante las interfaces {@code @Local} de {@code api}
 * ({@code *ServicioLocal}); las entidades solo las manejan los repositorios
 * de Jakarta Data ({@code repositorios}) y los mappers ({@code mapeo}).
 */
package uy.carga.tse.logica;
