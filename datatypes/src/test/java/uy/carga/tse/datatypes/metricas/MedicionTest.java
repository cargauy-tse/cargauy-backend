package uy.carga.tse.datatypes.metricas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MedicionTest {

    private static final long MS = 1_000_000;

    private final Medicion medicion = new Medicion();

    @Test
    void sinActividadDaCerosYLatenciasNulas() {
        MedicionDto foto = medicion.foto();

        assertEquals(0, foto.procesados());
        assertEquals(0, foto.descartados());
        assertEquals(Map.of(), foto.errores());
        assertNull(foto.latenciaMs());
        assertNull(foto.demoraMs());
        assertNull(foto.lag());
    }

    @Test
    void cuentaProcesadosDescartadosYErroresPorTipo() {
        medicion.procesado(MS);
        medicion.procesados(5, MS);
        medicion.descartado("MensajeInvalidoException");
        medicion.error(new IllegalStateException());
        medicion.error(new IllegalStateException());
        medicion.lag(42L);

        MedicionDto foto = medicion.foto();

        assertEquals(6, foto.procesados());
        assertEquals(1, foto.descartados());
        assertEquals(
            Map.of("MensajeInvalidoException", 1L, "IllegalStateException", 2L),
            foto.errores()
        );
        assertEquals(2, foto.latenciaMs().muestras());
        assertEquals(42L, foto.lag());
    }

    @Test
    void calculaLosPercentilesConNearestRank() {
        for (int i = 1; i <= 100; i++) {
            medicion.procesado(i * MS);
        }

        LatenciaDto latencia = medicion.foto().latenciaMs();

        assertEquals(100, latencia.muestras());
        assertEquals(50.0, latencia.p50());
        assertEquals(95.0, latencia.p95());
        assertEquals(99.0, latencia.p99());
        assertEquals(100.0, latencia.max());
    }

    @Test
    void laVentanaGuardaSoloLasUltimasMuestras() {
        for (int i = 0; i < Medicion.TAMANIO_VENTANA; i++) {
            medicion.procesado(1000 * MS);
        }
        for (int i = 0; i < Medicion.TAMANIO_VENTANA; i++) {
            medicion.procesado(MS);
        }

        LatenciaDto latencia = medicion.foto().latenciaMs();

        assertEquals(Medicion.TAMANIO_VENTANA, latencia.muestras());
        assertEquals(1.0, latencia.max());
    }

    @Test
    void lasDemorasNegativasCuentanComoCero() {
        medicion.demora(Duration.ofSeconds(-5));

        assertEquals(0.0, medicion.foto().demoraMs().max());
    }

    @Test
    void elMapaParaMongoVuelveALaMismaFoto() {
        medicion.procesado(3 * MS);
        medicion.descartado("EventoInvalidoException");
        medicion.demora(Duration.ofMillis(250));
        medicion.lag(7L);
        MedicionDto foto = medicion.foto();

        assertEquals(foto, Medicion.desdeMapa(Medicion.aMapa(foto)));
    }

    @Test
    void elMapaParaMongoSoportaLagYLatenciasNulas() {
        MedicionDto foto = medicion.foto();

        assertEquals(foto, Medicion.desdeMapa(Medicion.aMapa(foto)));
    }

    @Test
    void desdeMapaAceptaEnterosDeMongoComoInteger() {
        // Mongo devuelve int32 como Integer aunque se haya guardado un Long
        MedicionDto foto = Medicion.desdeMapa(
            Map.of("procesados", 3, "descartados", 0, "errores", Map.of("X", 2))
        );

        assertEquals(3, foto.procesados());
        assertEquals(Map.of("X", 2L), foto.errores());
        assertNull(foto.lag());
    }
}
