package uy.carga.tse.logica.configuracion;

import java.time.Duration;
import uy.carga.tse.datatypes.configuracion.DetalleConfiguracionFiscalizacionDto;
import uy.carga.tse.datatypes.configuracion.ModificarConfiguracionFiscalizacionDto;
import uy.carga.tse.entidades.ConfiguracionSistema;

public final class ConfiguracionMapper {

    private ConfiguracionMapper() {}

    public static DetalleConfiguracionFiscalizacionDto aDetalle(
        ConfiguracionSistema c
    ) {
        return new DetalleConfiguracionFiscalizacionDto(
            c.getToleranciaExcesoCarga(),
            c.getToleranciaDesvioRuta(),
            c.getToleranciaDiferenciaPesoBalanzas(),
            c.getPeriodoDescargo().toHours(),
            c.getPeriodoMaximoViaje().toHours(),
            c.getCantidadInfraccionesRecurrentes(),
            c.getPeriodoInfraccionRecurrente().toDays()
        );
    }

    /** Copia los valores del DTO sobre la configuracion. */
    public static void aplicar(
        ModificarConfiguracionFiscalizacionDto dto,
        ConfiguracionSistema c
    ) {
        c.setToleranciaExcesoCarga(dto.toleranciaExcesoCarga());
        c.setToleranciaDesvioRuta(dto.toleranciaDesvioRutaMetros());
        c.setToleranciaDiferenciaPesoBalanzas(
            dto.toleranciaDiferenciaPesoBalanzas()
        );
        c.setPeriodoDescargo(Duration.ofHours(dto.periodoDescargoHoras()));
        c.setPeriodoMaximoViaje(
            Duration.ofHours(dto.periodoMaximoViajeHoras())
        );
        c.setCantidadInfraccionesRecurrentes(
            dto.cantidadInfraccionesRecurrentes()
        );
        c.setPeriodoInfraccionRecurrente(
            Duration.ofDays(dto.periodoInfraccionRecurrenteDias())
        );
    }
}
