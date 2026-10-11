package uy.carga.tse.logica.empresa;

import java.util.Arrays;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

public final class EmpresaMapper {

    private EmpresaMapper() {}

    public static Empresa aEntidad(CrearEmpresaDto dto) {
        return armar(
            dto.nombre(),
            dto.razonSocial(),
            dto.numero(),
            dto.direccion(),
            dto.rubro()
        );
    }

    public static Empresa aEntidad(ModificarEmpresaDto dto) {
        return armar(
            dto.nombre(),
            dto.razonSocial(),
            dto.numero(),
            dto.direccion(),
            dto.rubro()
        );
    }

    public static ResumenEmpresaDto aResumen(Empresa e) {
        return new ResumenEmpresaDto(
            e.getId(),
            e.getNombre(),
            e.getNumero(),
            e.getRubro().name()
        );
    }

    public static DetalleEmpresaDto aDetalle(
        Empresa e,
        DetallePermisoDto permiso
    ) {
        return new DetalleEmpresaDto(
            e.getId(),
            e.getNombre(),
            e.getRazonSocial(),
            e.getNumero(),
            e.getDireccion(),
            e.getRubro().name(),
            permiso
        );
    }

    private static Empresa armar(
        String nombre,
        String razonSocial,
        String numero,
        String direccion,
        String rubro
    ) {
        Empresa empresa = new Empresa();
        empresa.setNombre(nombre);
        empresa.setRazonSocial(razonSocial);
        empresa.setNumero(numero);
        empresa.setDireccion(direccion);
        empresa.setRubro(parsearRubro(rubro));
        return empresa;
    }

    private static Rubro parsearRubro(String valor) {
        try {
            return Rubro.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.RUBRO_INVALIDO,
                "Rubro invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(Rubro.values())
            );
        }
    }
}
