package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

class ViajeFinalizadoTest {

    @Test
    void vuelveIgualDelJson() {
        ViajeFinalizado mensaje = new ViajeFinalizado(
            UUID.randomUUID(),
            UUID.randomUUID()
        );

        assertEquals(mensaje, ViajeFinalizado.desdeJson(mensaje.aJson()));
    }

    @Test
    void rechazaLosMensajesMalFormados() {
        for (String json : new String[] {
            null,
            "no es json",
            "{\"guiaId\":\"" + UUID.randomUUID() + "\"}",
            "{\"guiaId\":\"x\",\"finId\":\"" + UUID.randomUUID() + "\"}",
            "{\"guiaId\":1,\"finId\":2}",
        }) {
            assertThrows(
                MensajeInvalidoException.class,
                () -> ViajeFinalizado.desdeJson(json),
                String.valueOf(json)
            );
        }
    }
}
