package uy.carga.tse.entidades;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.enums.EstadoInfraccion;

class InfraccionTest {

    @Test
    void naceNotificada() {
        assertEquals(EstadoInfraccion.NOTIFICADA, new Infraccion().getEstado());
    }

    @Test
    void cambiaDeEstadoSiLaTransicionEstaPrevista() {
        Infraccion infraccion = new Infraccion();
        infraccion.cambiarEstado(EstadoInfraccion.EN_DESCARGO);
        infraccion.cambiarEstado(EstadoInfraccion.CONFIRMADA);

        assertEquals(EstadoInfraccion.CONFIRMADA, infraccion.getEstado());
    }

    @Test
    void rechazaUnaTransicionNoPrevistaSinCambiarElEstado() {
        Infraccion infraccion = new Infraccion();

        assertThrows(TransicionInvalidaException.class, () ->
            infraccion.cambiarEstado(EstadoInfraccion.NOTIFICADA)
        );
        assertEquals(EstadoInfraccion.NOTIFICADA, infraccion.getEstado());
    }

    @Test
    void unaInfraccionResueltaNoCambiaMas() {
        Infraccion infraccion = new Infraccion();
        infraccion.cambiarEstado(EstadoInfraccion.DESESTIMADA);

        for (EstadoInfraccion destino : EstadoInfraccion.values()) {
            assertThrows(TransicionInvalidaException.class, () ->
                infraccion.cambiarEstado(destino)
            );
        }
    }
}
