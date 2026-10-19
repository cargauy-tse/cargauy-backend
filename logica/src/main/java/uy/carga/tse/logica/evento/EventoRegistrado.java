package uy.carga.tse.logica.evento;

import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;

/**
 * Resultado de {@link EventoViajeServicioLocal#registrar}.
 *
 * @param evento el evento registrado
 * @param nuevo  false si ya estaba registrado (la app lo reenvio)
 */
public record EventoRegistrado(DetalleEventoViajeDto evento, boolean nuevo) {}
