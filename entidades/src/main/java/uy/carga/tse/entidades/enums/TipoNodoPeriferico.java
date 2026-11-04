package uy.carga.tse.entidades.enums;

/**
 * Tipo de nodo periferico. Puede haber varios de cada tipo, y todos se
 * encienden, apagan y consultan igual (ver ClienteNodoPeriferico). Los de
 * tracking publican eventos por Kafka; a los de balanzas el nucleo les pide
 * los pesajes (ver SistemaBalanzasHttp).
 */
public enum TipoNodoPeriferico {
    TRACKING,
    BALANZAS,
}
