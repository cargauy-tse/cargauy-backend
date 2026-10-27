package uy.carga.tse.logica.dashboard;

import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/** Cantidad de infracciones de un tipo que estan en un estado. */
public record FilaInfracciones(
    TipoInfraccion tipo,
    EstadoInfraccion estado,
    long cantidad
) {}
