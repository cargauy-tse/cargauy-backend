package uy.carga.tse.logica.viaje;

import java.util.List;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;

/**
 * Lo que las auditorias de un viaje finalizado necesitan, ya cargado (ver
 * {@link ViajesAuditables}).
 *
 * @param eventos todos los eventos de la guia en orden cronologico, incluidos
 *                el inicio y el fin
 */
public record ViajeAuditable(
    Guia guia,
    Vehiculo vehiculo,
    EventoInicio inicio,
    EventoFin fin,
    List<EventoViaje> eventos
) {}
