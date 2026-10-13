package uy.carga.tse.logica.guia;

import java.util.Arrays;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.comun.Coordenadas;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.EmpresaMapper;

public final class GuiaMapper {

    private GuiaMapper() {}

    /** Sin empresa, vehiculo, chofer ni estado: los asigna el servicio. */
    public static Guia aEntidad(CrearGuiaDto dto) {
        Guia guia = new Guia();
        guia.setRubroCliente(EmpresaMapper.parsearRubro(dto.rubroCliente()));
        guia.setTipoCarga(parsearTipoCarga(dto.tipoCarga()));
        guia.setPesoCarga(dto.pesoCarga());
        guia.setFecha(dto.fecha());
        guia.setOrigen(dto.origen().trim());
        guia.setDestino(dto.destino().trim());
        guia.setUbicacionOrigen(Coordenadas.aPunto(dto.ubicacionOrigen()));
        guia.setUbicacionDestino(Coordenadas.aPunto(dto.ubicacionDestino()));
        return guia;
    }

    public static DetalleGuiaDto aDetalle(Guia g) {
        return new DetalleGuiaDto(
            g.getId(),
            g.getEmpresa().getId(),
            g.getRubroCliente().name(),
            g.getTipoCarga().name(),
            g.getPesoCarga(),
            g.getFecha(),
            g.getOrigen(),
            g.getDestino(),
            Coordenadas.aDto(g.getUbicacionOrigen()),
            Coordenadas.aDto(g.getUbicacionDestino()),
            g.getEstado().name(),
            g.getVehiculo() == null ? null : g.getVehiculo().getId(),
            g.getChofer() == null ? null : g.getChofer().getUsuario().getId(),
            g.getCreado()
        );
    }

    private static TipoCarga parsearTipoCarga(String valor) {
        try {
            return TipoCarga.valueOf(valor.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                CodigoError.TIPO_CARGA_INVALIDO,
                "Tipo de carga invalido: " +
                    valor +
                    ". Valores posibles: " +
                    Arrays.toString(TipoCarga.values())
            );
        }
    }
}
