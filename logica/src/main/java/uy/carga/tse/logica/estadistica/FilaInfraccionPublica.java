package uy.carga.tse.logica.estadistica;

import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/** Infracciones confirmadas de una empresa de un tipo. */
public record FilaInfraccionPublica(
    UUID empresaId,
    TipoInfraccion tipo,
    Long cantidad
) {}
