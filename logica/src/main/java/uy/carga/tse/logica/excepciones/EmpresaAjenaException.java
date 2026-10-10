package uy.carga.tse.logica.excepciones;

import java.util.UUID;

/** La operacion es solo para los encargados de la empresa. */
public class EmpresaAjenaException extends AccesoDenegadoException {

    public EmpresaAjenaException(UUID empresaId) {
        super("El usuario no es encargado de la empresa " + empresaId);
    }
}
