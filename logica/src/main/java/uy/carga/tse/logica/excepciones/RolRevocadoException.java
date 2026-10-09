package uy.carga.tse.logica.excepciones;

import java.util.UUID;
import uy.carga.tse.entidades.enums.Rol;

/** El token es valido pero el usuario ya no tiene el rol que lleva. */
public class RolRevocadoException extends NoAutenticadoException {

    public RolRevocadoException(UUID usuarioId, Rol rol) {
        super("El usuario " + usuarioId + " ya no tiene el rol " + rol);
    }
}
