package uy.carga.tse.logica.empresa;

import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;

/** La operacion es solo para los encargados de la empresa. */
public class EmpresaAjenaException extends AccesoDenegadoException {

    public EmpresaAjenaException(UUID empresaId) {
        super(
            CodigoError.EMPRESA_AJENA,
            "El usuario no es encargado de la empresa " + empresaId
        );
    }
}
