package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.guia.PosicionRecorridoDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.logica.tracking.PosicionAuditada;
import uy.carga.tse.logica.tracking.PosicionTracking;

class RecorridosTest {

    private static final BigDecimal TOLERANCIA = new BigDecimal("500");
    private static final Instant INICIO = Instant.parse("2026-10-20T11:00:00Z");

    @Test
    void devuelveLasPosicionesEnOrdenConSusExtremos() {
        RecorridoGuiaDto recorrido = Recorridos.aDto(
            List.of(posicion(0, 0.0), posicion(1, 0.0), posicion(2, 0.0)),
            TOLERANCIA,
            false
        );

        assertEquals(
            List.of(
                new PosicionRecorridoDto(INICIO, -34.0, -56.0, false),
                new PosicionRecorridoDto(
                    INICIO.plusSeconds(30),
                    -34.01,
                    -56.0,
                    false
                ),
                new PosicionRecorridoDto(
                    INICIO.plusSeconds(60),
                    -34.02,
                    -56.0,
                    false
                )
            ),
            recorrido.posiciones()
        );
        assertEquals(INICIO, recorrido.desde());
        assertEquals(INICIO.plusSeconds(60), recorrido.hasta());
        assertFalse(recorrido.enCurso());
    }

    @Test
    void sumaLaDistanciaEntrePosicionesConsecutivas() {
        // 0.01 grados de latitud: ~1.112 km por tramo
        RecorridoGuiaDto recorrido = Recorridos.aDto(
            List.of(posicion(0, 0.0), posicion(1, 0.0), posicion(2, 0.0)),
            TOLERANCIA,
            true
        );

        assertEquals(new BigDecimal("2.224"), recorrido.distanciaKm());
        assertTrue(recorrido.enCurso());
    }

    @Test
    void marcaFueraDeRutaLasPosicionesMasLejosQueLaTolerancia() {
        RecorridoGuiaDto recorrido = Recorridos.aDto(
            List.of(posicion(0, 0.0), posicion(1, 500.0), posicion(2, 500.1)),
            TOLERANCIA,
            false
        );

        assertEquals(
            List.of(false, false, true),
            recorrido
                .posiciones()
                .stream()
                .map(PosicionRecorridoDto::fueraDeRuta)
                .toList()
        );
    }

    @Test
    void sinDistanciasNingunaPosicionQuedaFueraDeRuta() {
        RecorridoGuiaDto recorrido = Recorridos.aDto(
            List.of(posicion(0, null), posicion(1, null)),
            TOLERANCIA,
            false
        );

        assertTrue(
            recorrido
                .posiciones()
                .stream()
                .noneMatch(PosicionRecorridoDto::fueraDeRuta)
        );
    }

    @Test
    void conUnaSolaPosicionLaDistanciaEsCero() {
        RecorridoGuiaDto recorrido = Recorridos.aDto(
            List.of(posicion(0, 900.0)),
            TOLERANCIA,
            false
        );

        assertEquals(new BigDecimal("0.000"), recorrido.distanciaKm());
        assertEquals(1, recorrido.posiciones().size());
    }

    private static PosicionAuditada posicion(int i, Double distancia) {
        return new PosicionAuditada(
            new PosicionTracking(
                INICIO.plusSeconds(30L * i),
                -56.0,
                -34.0 - i * 0.01
            ),
            distancia
        );
    }
}
