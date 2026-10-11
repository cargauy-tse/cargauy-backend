package uy.carga.tse.logica.empresa;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

public final class PermisoMapper {

    private PermisoMapper() {}

    /** {@code archivo} y {@code urlArchivo} pueden ser null. */
    public static DetallePermisoDto aDetalle(
        Permiso p,
        Archivo archivo,
        String urlArchivo
    ) {
        return new DetallePermisoDto(
            p.getId(),
            p.getCodigoValidacion(),
            p.getFechaVencimiento(),
            archivo == null ? null : archivo.getNombre(),
            urlArchivo
        );
    }

    /** Fecha en formato ISO (yyyy-MM-dd). */
    public static LocalDate parsearFecha(String valor) {
        try {
            return LocalDate.parse(valor.trim());
        } catch (DateTimeParseException e) {
            throw new ValidacionNegocioException(
                CodigoError.FECHA_INVALIDA,
                "Fecha invalida: " + valor + ". Formato esperado: yyyy-MM-dd"
            );
        }
    }
}
