package uy.carga.tse.logica.comun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CedulaTest {

    @Test
    void dejaSoloLosDigitos() {
        assertEquals("12345678", Cedula.normalizar("1.234.567-8"));
        assertEquals("12345678", Cedula.normalizar(" 12345678 "));
        assertEquals("12345678", Cedula.normalizar("12345678"));
        assertEquals("", Cedula.normalizar("sin digitos"));
        assertNull(Cedula.normalizar(null));
    }

    @Test
    void tieneFormatoValidoConEntreSeisYOchoDigitos() {
        assertTrue(Cedula.tieneFormatoValido("123456"));
        assertTrue(Cedula.tieneFormatoValido("12345678"));
        assertFalse(Cedula.tieneFormatoValido("12345"));
        assertFalse(Cedula.tieneFormatoValido("123456789"));
        assertFalse(Cedula.tieneFormatoValido("1.234.567-8"));
        assertFalse(Cedula.tieneFormatoValido(""));
        assertFalse(Cedula.tieneFormatoValido(null));
    }
}
