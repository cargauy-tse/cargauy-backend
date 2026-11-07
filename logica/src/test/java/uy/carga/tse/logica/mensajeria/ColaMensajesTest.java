package uy.carga.tse.logica.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.MensajeSaliente;

class ColaMensajesTest {

    private static final String TRACEPARENT =
        "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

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

    @Test
    void guardaLaTrazaDeLaOperacionEnCurso() {
        ColaMensajes cola = new ColaMensajes();
        cola.repositorio = mock(MensajeSalienteRepositorio.class);

        try (Traza.Ambito ambito = Traza.continuar(TRACEPARENT)) {
            cola.encolar(Topicos.VIAJE_FINALIZADO, "guia", "{}");
        }

        ArgumentCaptor<MensajeSaliente> mensaje = ArgumentCaptor.forClass(
            MensajeSaliente.class
        );
        verify(cola.repositorio).insert(mensaje.capture());
        assertTrue(
            mensaje
                .getValue()
                .getTraceparent()
                .startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-")
        );
    }

    @Test
    void sinOperacionEnCursoNoGuardaTraza() {
        ColaMensajes cola = new ColaMensajes();
        cola.repositorio = mock(MensajeSalienteRepositorio.class);

        cola.encolar(Topicos.VIAJE_FINALIZADO, "guia", "{}");

        ArgumentCaptor<MensajeSaliente> mensaje = ArgumentCaptor.forClass(
            MensajeSaliente.class
        );
        verify(cola.repositorio).insert(mensaje.capture());
        assertNull(mensaje.getValue().getTraceparent());
    }
}
