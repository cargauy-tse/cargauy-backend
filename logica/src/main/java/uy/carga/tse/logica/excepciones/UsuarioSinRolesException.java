package uy.carga.tse.logica.excepciones;

/** Las credenciales son correctas pero el usuario no tiene ningun rol. */
public class UsuarioSinRolesException extends AccesoDenegadoException {

    public UsuarioSinRolesException() {
        super("El usuario no tiene ningun rol asignado");
    }
}
