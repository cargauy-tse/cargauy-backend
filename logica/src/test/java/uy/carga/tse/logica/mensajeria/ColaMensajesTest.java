package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.entidades.MensajeSaliente;

class ColaMensajesTest {

    @Test
    void encolarGuardaElMensajeEnLaOutbox() {
        ColaMensajes cola = new ColaMensajes();
        cola.repositorio = mock(MensajeSalienteRepositorio.class);

        cola.encolar(Topicos.VIAJE_FINALIZADO, "guia", "{\"a\":1}");

        ArgumentCaptor<MensajeSaliente> mensaje = ArgumentCaptor.forClass(
            MensajeSaliente.class
        );
        verify(cola.repositorio).insert(mensaje.capture());
        assertEquals(Topicos.VIAJE_FINALIZADO, mensaje.getValue().getTopico());
        assertEquals("guia", mensaje.getValue().getClave());
        assertEquals("{\"a\":1}", mensaje.getValue().getValor());
    }
}
