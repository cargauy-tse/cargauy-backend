package uy.carga.tse.datatypes.publico;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Informacion publica del frontoffice (listados de informacion publica). Todo
 * va agregado: cada celda publicada incluye al menos {@code umbralEmpresas}
 * empresas distintas y no hay identificadores de empresas, vehiculos ni
 * choferes (R17, AC05).
 */
public record EstadisticasPublicasDto(
    int umbralEmpresas,
    // Periodo de viajes e infracciones (fechas de Uruguay, inclusive)
    LocalDate desde,
    LocalDate hasta,
    Instant generadoEn,
    // Empresas activas por rubro: cantidad = vehiculos, valor = capacidad de
    // carga total (kg)
    TablaEstadisticaDto empresasPorRubro,
    // Empresas activas segun su permiso: VIGENTE, VENCIDO o SIN_PERMISO
    TablaEstadisticaDto empresasPorPermiso,
    // Viajes finalizados por mes (clave yyyy-MM): cantidad = viajes, valor =
    // carga declarada (kg)
    TablaEstadisticaDto viajesPorMes,
    // Viajes finalizados por tipo de carga, mismas medidas que por mes
    TablaEstadisticaDto viajesPorTipoCarga,
    // Infracciones confirmadas por tipo: cantidad = infracciones
    TablaEstadisticaDto infraccionesPorTipo
) {}
