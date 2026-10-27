package uy.carga.tse.logica.dashboard;

import java.math.BigDecimal;
import uy.carga.tse.entidades.enums.Rubro;

/** Viajes finalizados y carga de las empresas de un rubro. */
public record FilaRubro(Rubro rubro, long viajes, BigDecimal peso) {}
