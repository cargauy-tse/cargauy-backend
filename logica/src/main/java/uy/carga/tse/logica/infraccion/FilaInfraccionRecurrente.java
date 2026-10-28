package uy.carga.tse.logica.infraccion;

import java.time.Instant;
import java.util.UUID;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;

public record FilaInfraccionRecurrente(
    UUID id,
    TipoInfraccionRecurrente tipo,
    UUID empresaId,
    String empresaNombre,
    Instant fecha
) {}
