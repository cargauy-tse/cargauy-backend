package uy.carga.tse.datatypes.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Indicadores del dashboard de autoridades (CU 31). Los filtros de periodo,
 * tipo de carga y zonas de origen y destino aplican a los viajes y a las infracciones; la
 * habilitacion de empresas y vehiculos es la situacion a la fecha
 * {@code fechaHabilitacion} (hoy) y no depende de los filtros.
 */
public record DashboardDto(
    FiltrosDashboardDto filtros,
    Instant generado,
    LocalDate fechaHabilitacion,
    HabilitacionDto empresas,
    HabilitacionDto vehiculos,
    // DIA, SEMANA o MES, segun el largo del periodo
    String granularidad,
    // Viajes finalizados (guias FINALIZADA por su fecha)
    List<ViajesPeriodoDto> viajesPorPeriodo,
    long viajes,
    BigDecimal pesoKg,
    // Uno por rubro de la empresa, aunque no tenga viajes
    List<VolumenRubroDto> volumenPorRubro,
    // Uno por tipo de infraccion, aunque no tenga casos
    List<InfraccionesTipoDto> infraccionesPorTipo,
    ResumenInfraccionesDto infracciones
) {}
