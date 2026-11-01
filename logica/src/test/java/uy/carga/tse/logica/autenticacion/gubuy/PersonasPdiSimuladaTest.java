package uy.carga.tse.logica.autenticacion.gubuy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import uy.carga.tse.logica.autenticacion.gubuy.PersonasPdi.DatosPersona;

class PersonasPdiSimuladaTest {

    private static final DatosPersona ANA = new DatosPersona(
        "Ana",
        "Perez",
        LocalDate.of(1990, 5, 17)
    );

    @Test
    void devuelveLosDatosDeUnaPersonaConfigurada() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "12345678;Ana;Perez;1990-05-17"
        );

        assertEquals(ANA, pdi.obtener("12345678").orElseThrow());
    }

    @Test
    void comparaLaCedulaSoloPorSusDigitos() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "1.234.567-8;Ana;Perez;1990-05-17"
        );

        assertEquals(ANA, pdi.obtener("12345678").orElseThrow());
        assertEquals(ANA, pdi.obtener(" 1.234.567-8 ").orElseThrow());
    }

    @Test
    void cargaVariasPersonasYRecortaLosEspacios() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            " 12345678 ; Ana ; Perez ; 1990-05-17 |" +
                "87654321;Beto;Gomez;2000-01-31"
        );

        assertEquals(ANA, pdi.obtener("12345678").orElseThrow());
        assertEquals(
            new DatosPersona("Beto", "Gomez", LocalDate.of(2000, 1, 31)),
            pdi.obtener("87654321").orElseThrow()
        );
    }

    @Test
    void unaCedulaDesconocidaEsVacia() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "12345678;Ana;Perez;1990-05-17"
        );

        assertTrue(pdi.obtener("87654321").isEmpty());
        assertTrue(pdi.obtener(null).isEmpty());
        assertTrue(pdi.obtener("").isEmpty());
    }

    @Test
    void sinDefinicionNoConoceANadie() {
        assertTrue(PersonasPdiSimulada.parsear(null).isEmpty());
        assertTrue(PersonasPdiSimulada.parsear("").isEmpty());
        assertTrue(PersonasPdiSimulada.parsear("   ").isEmpty());
        assertTrue(new PersonasPdiSimulada(null).obtener("12345678").isEmpty());
    }

    @Test
    void ignoraLasEntradasConCantidadDeCamposIncorrectaYCargaLasDemas() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "11111111;Sin;Fecha|" +
                "22222222;Uno;De;Mas;1990-01-01|" +
                "12345678;Ana;Perez;1990-05-17"
        );

        assertTrue(pdi.obtener("11111111").isEmpty());
        assertTrue(pdi.obtener("22222222").isEmpty());
        assertEquals(ANA, pdi.obtener("12345678").orElseThrow());
    }

    @Test
    void ignoraLasEntradasConFechaInvalida() {
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "11111111;Ana;Perez;17/05/1990|12345678;Ana;Perez;1990-05-17"
        );

        assertTrue(pdi.obtener("11111111").isEmpty());
        assertEquals(ANA, pdi.obtener("12345678").orElseThrow());
    }

    @Test
    void ignoraLasEntradasSinNombreOApellido() {
        // La PDI real (PersonasPdiSoap) rechaza una persona sin nombre o sin
        // apellido, y Usuario los exige
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "11111111;;Perez;1990-05-17|22222222;Ana; ;1990-05-17"
        );

        assertTrue(pdi.obtener("11111111").isEmpty());
        assertTrue(pdi.obtener("22222222").isEmpty());
    }

    @Test
    void ignoraLasEntradasSinCedula() {
        // Una entrada sin digitos quedaria con clave "" y responderia a
        // cualquier cedula sin digitos (o null)
        PersonasPdiSimulada pdi = new PersonasPdiSimulada(
            "sin-cedula;Ana;Perez;1990-05-17"
        );

        assertTrue(pdi.obtener(null).isEmpty());
        assertTrue(pdi.obtener("abc").isEmpty());
    }
}
