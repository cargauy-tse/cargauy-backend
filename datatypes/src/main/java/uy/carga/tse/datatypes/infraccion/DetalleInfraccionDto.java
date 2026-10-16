package uy.carga.tse.datatypes.infraccion;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DetalleInfraccionDto(
    UUID id,
    String tipo,
    String estado,
    UUID empresaId,
    String empresaNombre,
    // null si la infraccion no esta asociada a un vehiculo
    UUID vehiculoId,
    String matricula,
    // Estructura segun el tipo (ej. pesaje registrado y capacidad declarada)
    Map<String, Object> evidencia,
    Instant creado,
    Instant limiteDescargo,
    // null si no se presento
    DetalleDescargoDto descargo,
    // null si no se resolvio
    DetalleResolucionDto resolucion,
    // Solo para funcionarios; vacia para los encargados de la empresa
    List<AuditoriaInfraccionDto> auditoria,
    // Si el caller puede presentar el descargo / resolver ahora
    boolean puedePresentarDescargo,
    boolean puedeResolver
) {}
