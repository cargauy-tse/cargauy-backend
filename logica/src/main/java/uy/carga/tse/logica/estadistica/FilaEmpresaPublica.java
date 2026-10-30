package uy.carga.tse.logica.estadistica;

import java.math.BigDecimal;
import java.util.UUID;
import uy.carga.tse.entidades.enums.Rubro;

/**
 * Una empresa activa con el total de sus vehiculos, armada por la consulta.
 * Nunca sale del servidor: el id solo sirve para contar empresas distintas.
 */
public record FilaEmpresaPublica(
    UUID empresaId,
    Rubro rubro,
    Long vehiculos,
    // null si no tiene vehiculos
    BigDecimal capacidad
) {}
