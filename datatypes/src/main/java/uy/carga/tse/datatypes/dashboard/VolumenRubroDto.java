package uy.carga.tse.datatypes.dashboard;

import java.math.BigDecimal;

/** Carga transportada en viajes finalizados por empresas de un rubro. */
public record VolumenRubroDto(String rubro, long viajes, BigDecimal pesoKg) {}
