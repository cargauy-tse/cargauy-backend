package uy.carga.tse.logica.excepciones;

/**
 * El token no se puede aceptar: firma o emisor incorrectos, vencido, o con un
 * subject o rol que no se pueden interpretar.
 */
public class TokenInvalidoException extends NoAutenticadoException {

    public TokenInvalidoException(Throwable causa) {
        super("Token invalido", causa);
    }

    public TokenInvalidoException(String mensaje) {
        super(mensaje);
    }
}
