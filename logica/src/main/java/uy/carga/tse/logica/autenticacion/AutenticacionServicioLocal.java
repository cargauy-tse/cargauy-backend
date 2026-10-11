package uy.carga.tse.logica.autenticacion;

import jakarta.ejb.Local;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.enums.Rol;

@Local
public interface AutenticacionServicioLocal {
    /** Usuario registrado y todos sus roles. */
    record Cuenta(UUID id, Set<Rol> roles) {}

    DetalleSesionDto iniciarSesion(IniciarSesionDto dto)
        throws CredencialesInvalidasException;

    /** Usuario con esa cedula, si esta registrado. */
    Optional<Cuenta> cuentaPorCi(String ci);

    /**
     * Verifica que el usuario todavia tiene el rol con el que se emitio su
     * token.
     *
     * @throws RolRevocadoException si el usuario no existe o ya no tiene el rol
     */
    void exigirRol(UUID usuarioId, Rol rol) throws RolRevocadoException;
}
