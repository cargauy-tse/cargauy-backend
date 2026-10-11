package uy.carga.tse.logica.empresa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

class PermisoMapperTest {

    @Test
    void parsearFechaIso() {
        assertEquals(
            LocalDate.of(2027, 12, 31),
            PermisoMapper.parsearFecha(" 2027-12-31 ")
        );
    }

    @Test
    void parsearFechaInvalida() {
        assertThrows(ValidacionNegocioException.class, () ->
            PermisoMapper.parsearFecha("31/12/2027")
        );
        assertThrows(ValidacionNegocioException.class, () ->
            PermisoMapper.parsearFecha("2027-02-30")
        );
    }
}
