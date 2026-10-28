package uy.carga.tse.datatypes.permiso;

import java.time.LocalDate;

/**
 * Respuesta de la validacion publica de un permiso. Solo informa el estado de
 * habilitacion (R17): si el resultado es NO_ENCONTRADO los datos de la empresa
 * van en null.
 */
public record ValidacionPermisoDto(
    ResultadoValidacionPermiso resultado,
    String nombreEmpresa,
    String numeroEmpresa,
    String rubro,
    LocalDate fechaVencimiento,
    // Dia (en Uruguay) contra el que se evaluo la vigencia
    LocalDate fechaConsulta
) {
    public static ValidacionPermisoDto noEncontrado(LocalDate fechaConsulta) {
        return new ValidacionPermisoDto(
            ResultadoValidacionPermiso.NO_ENCONTRADO,
            null,
            null,
            null,
            null,
            fechaConsulta
        );
    }
}
