package uy.carga.tse.logica.vehiculo;

import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;

public final class VehiculoMapper {

    private VehiculoMapper() {}

    public static Vehiculo aEntidad(CrearVehiculoDto dto) {
        return armar(
            dto.matricula(),
            dto.marca(),
            dto.modelo(),
            dto.peso(),
            dto.capacidad()
        );
    }

    public static Vehiculo aEntidad(ModificarVehiculoDto dto) {
        return armar(
            dto.matricula(),
            dto.marca(),
            dto.modelo(),
            dto.peso(),
            dto.capacidad()
        );
    }

    public static ResumenVehiculoDto aResumen(Vehiculo v) {
        return new ResumenVehiculoDto(
            v.getId(),
            v.getMatricula(),
            v.getMarca(),
            v.getModelo(),
            v.getEmpresa().getId()
        );
    }

    /** {@code itv} y {@code pnc} pueden ser null. */
    public static DetalleVehiculoDto aDetalle(
        Vehiculo v,
        DetalleItvDto itv,
        DetallePncDto pnc
    ) {
        return new DetalleVehiculoDto(
            v.getId(),
            v.getMatricula(),
            v.getMarca(),
            v.getModelo(),
            v.getPeso(),
            v.getCapacidad(),
            v.getEmpresa().getId(),
            itv,
            pnc
        );
    }

    /** {@code archivo} y {@code urlArchivo} pueden ser null. */
    public static DetalleItvDto aDetalleItv(
        InspeccionTecnicaVehicular itv,
        Archivo archivo,
        String urlArchivo
    ) {
        return new DetalleItvDto(
            itv.getId(),
            itv.getFechaVencimiento(),
            archivo == null ? null : archivo.getNombre(),
            urlArchivo
        );
    }

    /** {@code archivo} y {@code urlArchivo} pueden ser null. */
    public static DetallePncDto aDetallePnc(
        PermisoNacionalDeCirculacion pnc,
        Archivo archivo,
        String urlArchivo
    ) {
        return new DetallePncDto(
            pnc.getId(),
            pnc.getNumero(),
            pnc.getFechaVencimiento(),
            archivo == null ? null : archivo.getNombre(),
            urlArchivo
        );
    }

    private static Vehiculo armar(
        String matricula,
        String marca,
        String modelo,
        java.math.BigDecimal peso,
        java.math.BigDecimal capacidad
    ) {
        Vehiculo vehiculo = new Vehiculo();
        vehiculo.setMatricula(matricula);
        vehiculo.setMarca(marca);
        vehiculo.setModelo(modelo);
        vehiculo.setPeso(peso);
        vehiculo.setCapacidad(capacidad);
        return vehiculo;
    }
}
