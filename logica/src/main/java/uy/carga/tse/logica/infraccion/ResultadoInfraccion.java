package uy.carga.tse.logica.infraccion;

import java.util.UUID;

/**
 * Resultado de {@link InfraccionServicioLocal#registrar}: el id del caso (el
 * nuevo o el que ya existia) y si el hecho se registro ahora o ya estaba.
 */
public record ResultadoInfraccion(UUID id, boolean nueva) {}
