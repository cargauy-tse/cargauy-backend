package uy.carga.tse.entidades.enums;

import java.util.Set;

/**
 * Tipos de infraccion recurrente (DA014): uno por tipo de infraccion, salvo el
 * exceso de carga explicito e implicito, que se agrupan.
 */
public enum TipoInfraccionRecurrente {
    EXCESO_DE_CARGA_RECURRENTE(
        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
        TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO
    ),
    VEHICULO_SIN_HABILITACION_VIGENTE_RECURRENTE(
        TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE
    ),
    VIAJE_SIN_GUIA_RECURRENTE(TipoInfraccion.VIAJE_SIN_GUIA),
    DESVIO_DE_RUTA_RECURRENTE(TipoInfraccion.DESVIO_DE_RUTA),
    EVENTO_NO_NOTIFICADO_RECURRENTE(TipoInfraccion.EVENTO_NO_NOTIFICADO),
    SECUENCIA_DE_EVENTOS_IMPOSIBLE_RECURRENTE(
        TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE
    );

    private final Set<TipoInfraccion> tipos;

    TipoInfraccionRecurrente(TipoInfraccion... tipos) {
        this.tipos = Set.of(tipos);
    }

    /** Tipos de infraccion que se cuentan para esta recurrencia. */
    public Set<TipoInfraccion> getTipos() {
        return tipos;
    }

    /** La recurrencia en la que se cuenta una infraccion de ese tipo. */
    public static TipoInfraccionRecurrente de(TipoInfraccion tipo) {
        for (TipoInfraccionRecurrente recurrente : values()) {
            if (recurrente.tipos.contains(tipo)) {
                return recurrente;
            }
        }
        throw new IllegalArgumentException(
            "Tipo de infraccion sin recurrencia: " + tipo
        );
    }
}
