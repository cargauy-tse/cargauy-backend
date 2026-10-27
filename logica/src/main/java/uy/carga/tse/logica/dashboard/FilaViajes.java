package uy.carga.tse.logica.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Viajes finalizados en el intervalo que empieza en {@code inicio}. */
public record FilaViajes(LocalDate inicio, long viajes, BigDecimal peso) {}
