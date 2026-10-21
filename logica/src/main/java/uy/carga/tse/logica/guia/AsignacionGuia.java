package uy.carga.tse.logica.guia;

import java.util.UUID;

/**
 * Matricula del vehiculo y nombre del chofer asignados a una guia, armada
 * directamente por la consulta: la guia trae el vehiculo y el usuario del
 * chofer LAZY y los repositorios no los cargan solos. Los campos son null si
 * la guia no tiene vehiculo o chofer.
 */
public record AsignacionGuia(
    UUID guiaId,
    String vehiculoMatricula,
    String choferNombre,
    String choferApellido
) {}
