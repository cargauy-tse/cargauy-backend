package uy.carga.tse.logica.api;

import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;
import uy.carga.tse.logica.excepciones.RolRevocadoException;

@Local
public interface AutenticacionServicioLocal {
    DetalleSesionDto iniciarSesion(IniciarSesionDto dto)
        throws CredencialesInvalidasException;

    /**
     * Verifica que el usuario todavia tiene el rol con el que se emitio su
     * token.
     *
     * @throws RolRevocadoException si el usuario no existe o ya no tiene el rol
     */
    void exigirRol(UUID usuarioId, Rol rol) throws RolRevocadoException;
}
