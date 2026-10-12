package uy.carga.tse.logica.empresa;

import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Permiso;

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
}
