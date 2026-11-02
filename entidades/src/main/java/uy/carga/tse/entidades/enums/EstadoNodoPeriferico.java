package uy.carga.tse.entidades.enums;

/** Ultimo estado conocido de un nodo periferico. */
public enum EstadoNodoPeriferico {
    // Recien dado de alta, todavia no se consulto
    DESCONOCIDO,
    ENCENDIDO,
    APAGADO,
    // No respondio la ultima consulta (timeout, red, error HTTP, respuesta
    // ilegible)
    SIN_RESPUESTA,
}
