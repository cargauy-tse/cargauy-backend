package uy.carga.tse.logica.estadistica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.publico.CeldaEstadisticaDto;
import uy.carga.tse.datatypes.publico.TablaEstadisticaDto;

class TablaAgregadaTest {

    private static final int UMBRAL = 5;

    private final TablaAgregada<String> tabla = new TablaAgregada<>(
        List.of("A", "B", "C", "D"),
        clave -> clave,
        true
    );

    /** Suma una fila de cantidad 1 y valor 10 para cada una de n empresas nuevas. */
    private List<UUID> sumarEmpresas(String clave, int n) {
        List<UUID> empresas = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            UUID empresa = UUID.randomUUID();
            empresas.add(empresa);
            tabla.sumar(clave, empresa, 1, BigDecimal.TEN);
        }
        return empresas;
    }

    private static CeldaEstadisticaDto fila(TablaEstadisticaDto t, String c) {
        return t
            .filas()
            .stream()
            .filter(f -> c.equals(f.clave()))
            .findFirst()
            .orElseThrow();
    }

    @Test
    void publicaLasCeldasQueAlcanzanElUmbralYLasVacias() {
        sumarEmpresas("A", 5);
        sumarEmpresas("B", 7);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertEquals(
            List.of("A", "B", "C", "D"),
            t.filas().stream().map(CeldaEstadisticaDto::clave).toList()
        );
        CeldaEstadisticaDto a = fila(t, "A");
        assertFalse(a.suprimida());
        assertEquals(5L, a.empresas());
        assertEquals(5L, a.cantidad());
        assertEquals(new BigDecimal("50"), a.valor());
        CeldaEstadisticaDto c = fila(t, "C");
        assertFalse(c.suprimida());
        assertEquals(0L, c.empresas());
        assertEquals(0L, c.cantidad());
        assertEquals(12L, t.total().empresas());
        assertEquals(new BigDecimal("120"), t.total().valor());
    }

    @Test
    void suprimeLaCeldaChicaYOtraParaQueNoSeDespejeDelTotal() {
        sumarEmpresas("A", 3);
        sumarEmpresas("B", 6);
        sumarEmpresas("C", 9);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        CeldaEstadisticaDto a = fila(t, "A");
        assertTrue(a.suprimida());
        assertNull(a.empresas());
        assertNull(a.cantidad());
        assertNull(a.valor());
        // B es la publicada mas chica: se suprime para proteger a A
        assertTrue(fila(t, "B").suprimida());
        assertFalse(fila(t, "C").suprimida());
        assertFalse(t.total().suprimida());
        assertEquals(18L, t.total().empresas());
    }

    @Test
    void noHaceFaltaSupresionSecundariaSiLasSuprimidasJuntasCubrenElUmbral() {
        sumarEmpresas("A", 3);
        sumarEmpresas("B", 4);
        sumarEmpresas("C", 9);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertTrue(fila(t, "A").suprimida());
        assertTrue(fila(t, "B").suprimida());
        assertFalse(fila(t, "C").suprimida());
    }

    @Test
    void cuentaEmpresasDistintasEntreCeldas() {
        // Las mismas 3 empresas en A y en B: juntas siguen siendo 3
        List<UUID> empresas = sumarEmpresas("A", 3);
        empresas.forEach(e -> tabla.sumar("B", e, 1, BigDecimal.ONE));
        sumarEmpresas("C", 6);
        sumarEmpresas("D", 8);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertTrue(fila(t, "A").suprimida());
        assertTrue(fila(t, "B").suprimida());
        assertTrue(fila(t, "C").suprimida());
        assertFalse(fila(t, "D").suprimida());
    }

    @Test
    void cuentaUnaVezALaEmpresaConVariasFilasEnLaMismaCelda() {
        UUID empresa = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            tabla.sumar("A", empresa, 1, BigDecimal.ONE);
        }

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertTrue(fila(t, "A").suprimida());
        assertTrue(t.total().suprimida());
    }

    @Test
    void suprimeTodoSiElTotalNoAlcanzaElUmbral() {
        sumarEmpresas("A", 2);
        sumarEmpresas("B", 2);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertTrue(fila(t, "A").suprimida());
        assertTrue(fila(t, "B").suprimida());
        assertFalse(fila(t, "C").suprimida());
        assertTrue(t.total().suprimida());
        assertNull(t.total().cantidad());
    }

    @Test
    void sinValorPublicaElValorEnNull() {
        TablaAgregada<String> sinValor = new TablaAgregada<>(
            List.of("A"),
            clave -> clave,
            false
        );
        for (int i = 0; i < 5; i++) {
            sinValor.sumar("A", UUID.randomUUID(), 2, null);
        }

        TablaEstadisticaDto t = sinValor.publicar(UMBRAL);

        assertEquals(10L, t.filas().get(0).cantidad());
        assertNull(t.filas().get(0).valor());
        assertNull(t.total().valor());
    }

    @Test
    void ignoraClavesFueraDeLaDimension() {
        tabla.sumar("Z", UUID.randomUUID(), 1, BigDecimal.ONE);

        TablaEstadisticaDto t = tabla.publicar(UMBRAL);

        assertEquals(4, t.filas().size());
        assertTrue(t.total().suprimida());
    }
}
