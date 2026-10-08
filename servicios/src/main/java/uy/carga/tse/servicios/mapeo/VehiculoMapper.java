package uy.carga.tse.servicios.mapeo;

import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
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

    public static DetalleVehiculoDto aDetalle(Vehiculo v) {
        return new DetalleVehiculoDto(
            v.getId(),
            v.getMatricula(),
            v.getMarca(),
            v.getModelo(),
            v.getPeso(),
            v.getCapacidad(),
            v.getEmpresa().getId()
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
