package uy.carga.tse.logica.seguridad.gubuy;

/**
 * gub.uy rechazo la autenticacion o el flujo es invalido (state, nonce, token, etc.).
 * Se mapea a 401. El mensaje es seguro para mostrar al cliente; el detalle va al log.
 */
public class GubUyAuthException extends RuntimeException {

    private final String code;

    public GubUyAuthException(String code, String message) {
        super(message);
        this.code = code;
    }

    public GubUyAuthException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** Codigo corto estilo OAuth (access_denied, invalid_grant, invalid_state, invalid_token...). */
    public String code() {
        return code;
    }
}
