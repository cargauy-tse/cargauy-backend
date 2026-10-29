package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

class InfraccionConfirmadaTest {

    @Test
    void vuelveIgualDelJson() {
        InfraccionConfirmada mensaje = new InfraccionConfirmada(
            UUID.randomUUID()
        );

        assertEquals(mensaje, InfraccionConfirmada.desdeJson(mensaje.aJson()));
    }

    @Test
    void rechazaLosMensajesMalFormados() {
        for (String json : new String[] {
            null,
            "no es json",
            "{}",
            "{\"infraccionId\":\"x\"}",
            "{\"infraccionId\":1}",
        }) {
            assertThrows(
                MensajeInvalidoException.class,
                () -> InfraccionConfirmada.desdeJson(json),
                String.valueOf(json)
            );
        }
    }
}
