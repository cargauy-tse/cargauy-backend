package uy.carga.tse.logica.excepciones;

import uy.carga.tse.entidades.enums.Rol;

/** Se pidio iniciar sesion con un rol que el usuario no tiene. */
public class RolNoAsignadoException extends AccesoDenegadoException {

    public RolNoAsignadoException(Rol rol) {
        super("El usuario no tiene el rol " + rol);
    }
}
