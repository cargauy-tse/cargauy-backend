package uy.carga.tse.entidades.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uy.carga.tse.entidades.enums.EstadoInfraccion.CONFIRMADA;
import static uy.carga.tse.entidades.enums.EstadoInfraccion.DESESTIMADA;
import static uy.carga.tse.entidades.enums.EstadoInfraccion.EN_DESCARGO;
import static uy.carga.tse.entidades.enums.EstadoInfraccion.NOTIFICADA;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EstadoInfraccionTest {

    // Unicas transiciones previstas por el ciclo de vida (letra 3.5 y DA008)
    private static final Map<
        EstadoInfraccion,
        Set<EstadoInfraccion>
    > PREVISTAS = Map.of(
        NOTIFICADA,
        EnumSet.of(EN_DESCARGO, CONFIRMADA, DESESTIMADA),
        EN_DESCARGO,
        EnumSet.of(CONFIRMADA, DESESTIMADA),
        CONFIRMADA,
        EnumSet.noneOf(EstadoInfraccion.class),
        DESESTIMADA,
        EnumSet.noneOf(EstadoInfraccion.class)
    );

    @Test
    void soloPermiteLasTransicionesPrevistas() {
        assertEquals(EnumSet.allOf(EstadoInfraccion.class), PREVISTAS.keySet());
        for (EstadoInfraccion origen : EstadoInfraccion.values()) {
            for (EstadoInfraccion destino : EstadoInfraccion.values()) {
                assertEquals(
                    PREVISTAS.get(origen).contains(destino),
                    origen.puedePasarA(destino),
                    origen + " -> " + destino
                );
            }
        }
    }

    @Test
    void ningunEstadoPuedeVolverASiMismo() {
        for (EstadoInfraccion estado : EstadoInfraccion.values()) {
            assertFalse(estado.puedePasarA(estado), estado.name());
        }
    }

    @Test
    void soloConfirmadaYDesestimadaSonFinales() {
        assertTrue(CONFIRMADA.esFinal());
        assertTrue(DESESTIMADA.esFinal());
        assertFalse(NOTIFICADA.esFinal());
        assertFalse(EN_DESCARGO.esFinal());
    }
}
