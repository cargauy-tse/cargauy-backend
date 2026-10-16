package uy.carga.tse.entidades.enums;

/**
 * Ciclo de vida de un caso de fiscalizacion:
 *
 * <pre>
 * NOTIFICADA -> EN_DESCARGO -> CONFIRMADA | DESESTIMADA
 *          \-> CONFIRMADA | DESESTIMADA (vencido el plazo de descargo)
 *
 * El caso nace NOTIFICADA: la deteccion avisa a la empresa en la misma
 * transaccion en que lo crea.
 * </pre>
 *
 * Las transiciones validas se definen solo aca ({@link #puedePasarA}); la
 * entidad {@code Infraccion} no permite cambiar el estado de otra forma.
 */
public enum EstadoInfraccion {
    NOTIFICADA,
    EN_DESCARGO,
    DESESTIMADA,
    CONFIRMADA;

    /** Si el caso puede pasar de este estado al destino. */
    public boolean puedePasarA(EstadoInfraccion destino) {
        return switch (this) {
            case NOTIFICADA -> destino == EN_DESCARGO ||
                destino == CONFIRMADA ||
                destino == DESESTIMADA;
            case EN_DESCARGO -> destino == CONFIRMADA || destino == DESESTIMADA;
            case CONFIRMADA, DESESTIMADA -> false;
        };
    }

    /** Si el caso ya fue resuelto y no admite mas cambios. */
    public boolean esFinal() {
        return this == CONFIRMADA || this == DESESTIMADA;
    }
}
