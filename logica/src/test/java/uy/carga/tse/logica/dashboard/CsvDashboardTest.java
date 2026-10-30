package uy.carga.tse.logica.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltrosDashboardDto;
import uy.carga.tse.datatypes.dashboard.HabilitacionDto;
import uy.carga.tse.datatypes.dashboard.InfraccionesTipoDto;
import uy.carga.tse.datatypes.dashboard.ResumenInfraccionesDto;
import uy.carga.tse.datatypes.dashboard.ViajesPeriodoDto;
import uy.carga.tse.datatypes.dashboard.VolumenRubroDto;
import uy.carga.tse.datatypes.dashboard.ZonaDto;

class CsvDashboardTest {

    @Test
    void generaUnaFilaPorValor() {
        LocalDate dia = LocalDate.of(2026, 10, 1);
        DashboardDto dashboard = new DashboardDto(
            new FiltrosDashboardDto(
                dia,
                dia,
                List.of("GRANEL", "GENERAL"),
                null,
                new ZonaDto(-34.9, -56.16, 25.5)
            ),
            Instant.parse("2026-10-26T01:00:00Z"),
            dia,
            4,
            new HabilitacionDto(10, 7),
            "DIA",
            List.of(
                new ViajesPeriodoDto(dia, dia, 2, new BigDecimal("1500.500"))
            ),
            2,
            new BigDecimal("1500.500"),
            List.of(
                new VolumenRubroDto("FORESTAL", 2, new BigDecimal("1500.500"))
            ),
            List.of(
                new InfraccionesTipoDto("DESVIO_DE_RUTA", 3, 1, 1, 1, 1.0 / 3)
            ),
            new ResumenInfraccionesDto(3, 1, 1, 1, 1.0 / 3, true)
        );

        String csv = CsvDashboard.generar(dashboard);
        List<String> lineas = List.of(csv.substring(1).split("\r\n"));

        assertTrue(csv.startsWith("﻿"));
        assertEquals("seccion;clave;indicador;valor", lineas.get(0));
        assertTrue(lineas.contains("filtros;;tipos_carga;GRANEL|GENERAL"));
        assertTrue(
            lineas.contains(
                "filtros;;zona_destino;-34.900000,-56.160000 radio 25.5 km"
            )
        );
        assertTrue(lineas.contains("filtros;;zona_origen;TODAS"));
        assertTrue(lineas.contains("empresas;2026-10-01;registradas;4"));
        assertTrue(lineas.contains("vehiculos;2026-10-01;habilitados;7"));
        assertTrue(
            lineas.contains(
                "viajes_por_dia;2026-10-01 a 2026-10-01;peso_kg;1500.500"
            )
        );
        assertTrue(lineas.contains("volumen_por_rubro;FORESTAL;viajes;2"));
        assertTrue(
            lineas.contains(
                "infracciones_por_tipo;DESVIO_DE_RUTA;tasa_confirmacion;0.3333"
            )
        );
        assertTrue(lineas.contains("infracciones_total;;solo_con_guia;true"));
    }

    @Test
    void escapaLosCamposConSeparadorOComillas() {
        assertEquals("simple", CsvDashboard.campo("simple"));
        assertEquals("\"a;b\"", CsvDashboard.campo("a;b"));
        assertEquals(
            "\"dice \"\"hola\"\"\"",
            CsvDashboard.campo("dice \"hola\"")
        );
    }
}
