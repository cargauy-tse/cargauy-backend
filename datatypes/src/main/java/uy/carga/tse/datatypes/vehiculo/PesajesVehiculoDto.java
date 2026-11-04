package uy.carga.tse.datatypes.vehiculo;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Pesajes de un vehiculo en un rango de fechas (inclusive en ambos extremos).
 *
 * @param vehiculoId        id del vehiculo
 * @param matricula         matricula del vehiculo
 * @param desde             primer dia del rango
 * @param hasta             ultimo dia del rango
 * @param pesajes           pesajes de los nodos que respondieron, del mas
 *                          viejo al mas reciente
 * @param nodosSinRespuesta nombres de los nodos de balanzas que no
 *                          respondieron (vacio si respondieron todos): si no
 *                          esta vacio, puede faltar algun pesaje
 */
public record PesajesVehiculoDto(
    UUID vehiculoId,
    String matricula,
    LocalDate desde,
    LocalDate hasta,
    List<PesajeVehiculoDto> pesajes,
    List<String> nodosSinRespuesta
) {}
