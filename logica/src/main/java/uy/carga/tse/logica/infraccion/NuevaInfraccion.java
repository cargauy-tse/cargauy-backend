package uy.carga.tse.logica.infraccion;

import java.util.Map;
import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Infraccion detectada por la fiscalizacion automatica, para
 * {@link InfraccionServicioLocal#registrar}.
 *
 * @param tipo       tipo de infraccion
 * @param empresaId  empresa responsable; puede ser null si se pasa el
 *                   vehiculo (se toma la empresa del vehiculo)
 * @param vehiculoId vehiculo involucrado; null si no se pudo identificar
 * @param claveHecho identifica el hecho que origino la infraccion, de forma
 *                   que reprocesar el mismo evento produzca la misma clave. Se
 *                   arma con el tipo y los datos que identifican el hecho,
 *                   ej. {@code EXCESO_DE_CARGA_EXPLICITO:SAB1234:<id pesaje>}
 *                   o {@code DESVIO_DE_RUTA:<id guia>}. Ver
 *                   {@link #clave(TipoInfraccion, Object...)}
 * @param evidencia  datos que respaldan la infraccion (ej. pesaje registrado
 *                   y capacidad declarada); se guarda como JSON
 */
public record NuevaInfraccion(
    TipoInfraccion tipo,
    UUID empresaId,
    UUID vehiculoId,
    String claveHecho,
    Map<String, Object> evidencia
) {
    /**
     * Clave de hecho estandar: el tipo seguido de las partes separadas por
     * ':'. Ej. {@code clave(VIAJE_SIN_GUIA, "SAB1234", LocalDate.of(...))}.
     */
    public static String clave(TipoInfraccion tipo, Object... partes) {
        StringBuilder clave = new StringBuilder(tipo.name());
        for (Object parte : partes) {
            clave.append(':').append(parte);
        }
        return clave.toString();
    }
}
