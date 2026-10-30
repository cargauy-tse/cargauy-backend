package uy.carga.tse.logica.infraccion;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Todo lo que muestra el acta de una infraccion, armado por una unica
 * consulta (ver InfraccionRepositorio#paraActa): no carga las entidades ni
 * los @OneToOne inversos de la empresa y el vehiculo.
 */
public record DatosActaInfraccion(
    UUID id,
    TipoInfraccion tipo,
    EstadoInfraccion estado,
    Map<String, Object> evidencia,
    Instant creado,
    Instant limiteDescargo,
    UUID empresaId,
    String empresaNombre,
    String empresaRazonSocial,
    String empresaNumero,
    String empresaDireccion,
    // null si la infraccion no esta asociada a un vehiculo
    String matricula,
    String vehiculoMarca,
    String vehiculoModelo,
    // null si no se presento
    String descargo,
    Instant descargoPresentado,
    // null si no se resolvio
    String fundamentoResolucion,
    Instant resuelta
) {}
