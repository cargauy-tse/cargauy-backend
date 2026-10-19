package uy.carga.tse.logica.evento;

import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;

/**
 * Cuando se puede registrar un evento del chofer, segun la etapa del evento y
 * el estado de la guia (que ya dice si hay inicio y fin):
 *
 * <pre>
 * APERTURA: la guia todavia no empezo (PENDIENTE, o NO_REALIZADA si el inicio
 *           se registro sin conexion y llega tarde)
 * DURANTE:  EN_CURSO
 * CIERRE:   EN_CURSO
 * </pre>
 *
 * El fin autogenerado es provisorio: mientras el fin sea del sistema se
 * aceptan los eventos que el chofer registro sin conexion antes de ese fin, y
 * el fin del chofer lo reemplaza.
 * <p>
 * El orden de los timestamps no se valida: una secuencia imposible es una
 * infraccion (SECUENCIA_DE_EVENTOS_IMPOSIBLE) que detecta la fiscalizacion.
 */
public final class ReglasEvento {

    private ReglasEvento() {}

    /**
     * Responde con un conflicto si el evento no se puede registrar.
     *
     * @param finActual el fin de la guia, si la guia esta FINALIZADA
     */
    public static void validar(
        Guia guia,
        EventoFin finActual,
        EventoViaje nuevo
    ) {
        EstadoGuia estado = guia.getEstado();
        switch (nuevo.etapa()) {
            case APERTURA -> {
                if (estado == EstadoGuia.INCOMPLETA) {
                    throw conflicto(
                        CodigoError.GUIA_INCOMPLETA,
                        "La guia no tiene vehiculo y chofer asignados"
                    );
                }
                if (
                    estado == EstadoGuia.EN_CURSO ||
                    estado == EstadoGuia.FINALIZADA
                ) {
                    throw conflicto(
                        CodigoError.VIAJE_YA_INICIADO,
                        "El viaje ya tiene un inicio registrado"
                    );
                }
            }
            case DURANTE -> exigirViajeAbierto(
                estado,
                finActual != null &&
                    esAutogenerado(finActual) &&
                    !nuevo.getTimestamp().isAfter(finActual.getTimestamp())
            );
            case CIERRE -> exigirViajeAbierto(
                estado,
                finActual != null && esAutogenerado(finActual)
            );
        }
    }

    /** Estado de la guia una vez registrado el evento. */
    public static EstadoGuia estadoTras(Guia guia, EventoViaje evento) {
        return switch (evento.etapa()) {
            case APERTURA -> EstadoGuia.EN_CURSO;
            case DURANTE -> guia.getEstado();
            case CIERRE -> EstadoGuia.FINALIZADA;
        };
    }

    /** Si el fin lo genero el sistema y el del chofer lo puede reemplazar. */
    public static boolean esAutogenerado(EventoFin fin) {
        return Boolean.TRUE.equals(fin.getAutogenerado());
    }

    /**
     * El viaje tiene que estar en curso, salvo que este finalizado y el fin
     * se pueda pasar por alto (ver la clase).
     */
    private static void exigirViajeAbierto(
        EstadoGuia estado,
        boolean finProvisorio
    ) {
        switch (estado) {
            case EN_CURSO -> {
            }
            case FINALIZADA -> {
                if (!finProvisorio) {
                    throw conflicto(
                        CodigoError.VIAJE_FINALIZADO,
                        "El viaje ya tiene un fin registrado"
                    );
                }
            }
            case INCOMPLETA, PENDIENTE, NO_REALIZADA -> throw conflicto(
                CodigoError.VIAJE_NO_INICIADO,
                "El viaje todavia no tiene un inicio registrado"
            );
        }
    }

    private static ConflictoException conflicto(
        CodigoError codigo,
        String mensaje
    ) {
        return new ConflictoException(codigo, mensaje);
    }
}
