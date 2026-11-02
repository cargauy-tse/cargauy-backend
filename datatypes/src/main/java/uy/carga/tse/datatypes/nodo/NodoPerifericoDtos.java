package uy.carga.tse.datatypes.nodo;

/** Constantes compartidas por los DTOs de nodos perifericos. */
public final class NodoPerifericoDtos {

    /**
     * Letras, digitos, punto, guion y guion bajo, empezando por letra o
     * digito: es lo que se puede poner en TRACKING_PROVEEDOR sin comillas.
     */
    public static final String PATRON_NOMBRE = "[A-Za-z0-9][A-Za-z0-9._-]*";

    private NodoPerifericoDtos() {}
}
