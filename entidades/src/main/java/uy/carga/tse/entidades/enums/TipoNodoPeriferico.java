package uy.carga.tse.entidades.enums;

/**
 * Tipo de nodo periferico. Por ahora solo los de tracking tienen
 * comportamiento (encender, apagar, estado); los demas se pueden registrar
 * pero el nucleo no los controla.
 */
public enum TipoNodoPeriferico {
    TRACKING,
    BALANZAS,
    PDI,
}
