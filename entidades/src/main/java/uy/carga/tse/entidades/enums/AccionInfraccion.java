package uy.carga.tse.entidades.enums;

/** Acciones que quedan en la pista de auditoria de una infraccion. */
public enum AccionInfraccion {
    // La crea la deteccion automatica (sin usuario); incluye el aviso a los
    // encargados de la empresa
    DETECCION,
    // Un encargado de la empresa presenta el descargo
    PRESENTACION_DESCARGO,
    // Un funcionario resuelve el caso
    CONFIRMACION,
    DESESTIMACION,
    DETECCION_RECURRENTE,
}
