package uy.carga.tse.logica.excepciones;

import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;

/** La operacion es solo para los encargados de la empresa. */
public class EmpresaAjenaException extends AccesoDenegadoException {

    public EmpresaAjenaException(UUID empresaId) {
        super(
            CodigoError.EMPRESA_AJENA,
            "El usuario no es encargado de la empresa " + empresaId
        );
    }
}
