package uy.carga.tse.logica.excepciones;

import uy.carga.tse.datatypes.error.CodigoError;

public class CredencialesInvalidasException extends NoAutenticadoException {

    public CredencialesInvalidasException() {
        super(CodigoError.CREDENCIALES_INVALIDAS, "Credenciales invalidas");
    }
}
