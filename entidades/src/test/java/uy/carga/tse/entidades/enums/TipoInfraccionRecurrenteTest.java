package uy.carga.tse.entidades.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TipoInfraccionRecurrenteTest {

    @Test
    void agrupaLosExcesosDeCarga() {
        assertEquals(
            TipoInfraccionRecurrente.EXCESO_DE_CARGA_RECURRENTE,
            TipoInfraccionRecurrente.de(
                TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO
            )
        );
        assertEquals(
            TipoInfraccionRecurrente.EXCESO_DE_CARGA_RECURRENTE,
            TipoInfraccionRecurrente.de(
                TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO
            )
        );
    }

    @Test
    void cadaTipoDeInfraccionEstaEnUnaSolaRecurrencia() {
        for (TipoInfraccion tipo : TipoInfraccion.values()) {
            long recurrencias = java.util.Arrays.stream(
                TipoInfraccionRecurrente.values()
            )
                .filter(r -> r.getTipos().contains(tipo))
                .count();
            assertEquals(1, recurrencias, tipo.name());
            assertTrue(
                TipoInfraccionRecurrente.de(tipo).getTipos().contains(tipo)
            );
        }
    }
}
