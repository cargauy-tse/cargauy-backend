package uy.carga.tse.logica.infraccion;

import java.time.Instant;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;

/**
 * Reglas del ciclo de vida que dependen del plazo de descargo (DA008). Las
 * transiciones posibles en si las define {@link EstadoInfraccion}.
 */
public final class ReglasInfraccion {

    private ReglasInfraccion() {}

    /** Si la empresa todavia puede presentar el descargo. */
    public static boolean descargoAbierto(
        Infraccion infraccion,
        Instant ahora
    ) {
        return (
            infraccion.getEstado() == EstadoInfraccion.NOTIFICADA &&
            !plazoVencido(infraccion, ahora)
        );
    }

    /**
     * Si el funcionario ya puede resolver: hay descargo, o se vencio el plazo
     * sin que la empresa lo presentara.
     */
    public static boolean resolucionHabilitada(
        Infraccion infraccion,
        Instant ahora
    ) {
        return switch (infraccion.getEstado()) {
            case EN_DESCARGO -> true;
            case NOTIFICADA -> plazoVencido(infraccion, ahora);
            default -> false;
        };
    }

    /**
     * Lleva la infraccion al estado destino, o responde con un conflicto si el
     * ciclo de vida no preve esa transicion.
     */
    public static void transicionar(
        Infraccion infraccion,
        EstadoInfraccion destino
    ) {
        if (!infraccion.getEstado().puedePasarA(destino)) {
            throw new ConflictoException(
                CodigoError.TRANSICION_INFRACCION_INVALIDA,
                "La infraccion " +
                    infraccion.getId() +
                    " no puede pasar de " +
                    infraccion.getEstado() +
                    " a " +
                    destino
            );
        }
        infraccion.cambiarEstado(destino);
    }

    private static boolean plazoVencido(Infraccion infraccion, Instant ahora) {
        Instant limite = infraccion.getLimiteDescargo();
        return limite != null && ahora.isAfter(limite);
    }
}
