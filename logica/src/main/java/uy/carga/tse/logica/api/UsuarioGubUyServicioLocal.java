package uy.carga.tse.logica.api;

import jakarta.ejb.Local;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.entidades.enums.Rol;

/**
 * Usuarios que se autentican con gub.uy: busqueda por cedula y alta en la
 * primera autenticacion.
 */
@Local
public interface UsuarioGubUyServicioLocal {
    /** Usuario ya registrado y todos sus roles (tambien los internos). */
    record Cuenta(UUID id, Set<Rol> roles) {}

    /** Datos para registrar a un ciudadano que entra por primera vez. */
    record NuevoUsuario(
        String ci,
        String nombre,
        String apellido,
        String email,
        LocalDate fechaNacimiento
    ) {}

    Optional<Cuenta> buscarPorCi(String ci);

    /**
     * Registra al ciudadano sin contrasenia y sin roles: los roles los asignan
     * los funcionarios (empresas, choferes) y los administradores.
     *
     * @throws uy.carga.tse.logica.excepciones.ConflictoException si la cedula
     *         o el correo ya estan registrados
     */
    Cuenta registrar(NuevoUsuario datos);
}
