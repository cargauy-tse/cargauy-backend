package uy.carga.tse.logica.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltroDashboardParams;
import uy.carga.tse.datatypes.dashboard.InfraccionesTipoDto;
import uy.carga.tse.datatypes.dashboard.ViajesPeriodoDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

class DashboardServicioTest {

    // 26/10/2026 01:00 UTC = 25/10/2026 22:00 en Uruguay
    private static final Instant AHORA = Instant.parse("2026-10-26T01:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 10, 25);

    private final DashboardServicio servicio = new DashboardServicio();
    private final FiltroDashboardParams params = new FiltroDashboardParams();

    @BeforeEach
    void preparar() {
        servicio.reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
        servicio.consultas = mock(DashboardConsultas.class);
        when(servicio.consultas.empresas(any())).thenReturn(
            new ConteoHabilitacion(4, 3)
        );
        when(servicio.consultas.vehiculos(any())).thenReturn(
            new ConteoHabilitacion(10, 7)
        );
    }

    @Test
    void usaLosUltimosDoceMesesEnHoraDeUruguayPorDefecto() {
        DashboardDto dashboard = servicio.obtener(params);

        assertEquals(LocalDate.of(2025, 11, 1), dashboard.filtros().desde());
        assertEquals(HOY, dashboard.filtros().hasta());
        assertEquals(HOY, dashboard.fechaHabilitacion());
        assertEquals("MES", dashboard.granularidad());
        assertEquals(12, dashboard.viajesPorPeriodo().size());
        verify(servicio.consultas).empresas(HOY);
        verify(servicio.consultas).vehiculos(HOY);
    }

    @Test
    void cuentaLasInfraccionesDesdeElInicioDelDiaEnUruguay() {
        params.setDesde("2026-10-01");
        params.setHasta("2026-10-25");

        servicio.obtener(params);

        verify(servicio.consultas).infracciones(
            any(),
            eq(Instant.parse("2026-10-01T03:00:00Z")),
            eq(Instant.parse("2026-10-26T03:00:00Z"))
        );
    }

    @Test
    void eligeLaGranularidadSegunElLargoDelPeriodo() {
        LocalDate desde = LocalDate.of(2026, 1, 1);
        assertEquals(Granularidad.DIA, Granularidad.para(desde, desde));
        assertEquals(
            Granularidad.DIA,
            Granularidad.para(desde, LocalDate.of(2026, 1, 31))
        );
        assertEquals(
            Granularidad.SEMANA,
            Granularidad.para(desde, LocalDate.of(2026, 2, 1))
        );
        assertEquals(
            Granularidad.SEMANA,
            Granularidad.para(desde, LocalDate.of(2026, 7, 2))
        );
        assertEquals(
            Granularidad.MES,
            Granularidad.para(desde, LocalDate.of(2026, 7, 3))
        );
    }

    @Test
    void completaLosPeriodosSinViajesYRecortaLosExtremos() {
        // Miercoles 7 a martes 20 de octubre: semanas del 5, 12 y 19
        FiltroDashboard filtro = new FiltroDashboard(
            LocalDate.of(2026, 10, 7),
            LocalDate.of(2026, 10, 20),
            Set.of(),
            null,
            null
        );

        List<ViajesPeriodoDto> serie = DashboardServicio.serie(
            filtro,
            Granularidad.SEMANA,
            List.of(
                new FilaViajes(
                    LocalDate.of(2026, 10, 12),
                    3,
                    new BigDecimal("4500.000")
                )
            )
        );

        assertEquals(3, serie.size());
        assertEquals(LocalDate.of(2026, 10, 7), serie.get(0).desde());
        assertEquals(LocalDate.of(2026, 10, 11), serie.get(0).hasta());
        assertEquals(0, serie.get(0).viajes());
        assertEquals(3, serie.get(1).viajes());
        assertEquals(new BigDecimal("4500.000"), serie.get(1).pesoKg());
        assertEquals(LocalDate.of(2026, 10, 19), serie.get(2).desde());
        assertEquals(LocalDate.of(2026, 10, 20), serie.get(2).hasta());
    }

    @Test
    void sumaLosTotalesDeViajesYCompletaTodosLosRubros() {
        when(servicio.consultas.viajesPorPeriodo(any(), any())).thenReturn(
            List.of(
                new FilaViajes(
                    LocalDate.of(2026, 9, 1),
                    2,
                    new BigDecimal("1000.500")
                ),
                new FilaViajes(
                    LocalDate.of(2026, 10, 1),
                    1,
                    new BigDecimal("200.000")
                )
            )
        );
        when(servicio.consultas.volumenPorRubro(any())).thenReturn(
            List.of(
                new FilaRubro(Rubro.FORESTAL, 3, new BigDecimal("1200.500"))
            )
        );

        DashboardDto dashboard = servicio.obtener(params);

        assertEquals(3, dashboard.viajes());
        assertEquals(new BigDecimal("1200.500"), dashboard.pesoKg());
        assertEquals(Rubro.values().length, dashboard.volumenPorRubro().size());
        assertEquals(
            3,
            dashboard
                .volumenPorRubro()
                .stream()
                .filter(r -> r.rubro().equals("FORESTAL"))
                .findFirst()
                .orElseThrow()
                .viajes()
        );
        assertEquals(4, dashboard.empresas().registrados());
        assertEquals(7, dashboard.vehiculos().habilitados());
    }

    @Test
    void calculaLaTasaDeConfirmadasSobreDetectadas() {
        when(servicio.consultas.infracciones(any(), any(), any())).thenReturn(
            List.of(
                fila(
                    TipoInfraccion.DESVIO_DE_RUTA,
                    EstadoInfraccion.CONFIRMADA,
                    1
                ),
                fila(
                    TipoInfraccion.DESVIO_DE_RUTA,
                    EstadoInfraccion.DESESTIMADA,
                    1
                ),
                fila(
                    TipoInfraccion.DESVIO_DE_RUTA,
                    EstadoInfraccion.NOTIFICADA,
                    1
                ),
                fila(
                    TipoInfraccion.DESVIO_DE_RUTA,
                    EstadoInfraccion.EN_DESCARGO,
                    1
                ),
                fila(
                    TipoInfraccion.VIAJE_SIN_GUIA,
                    EstadoInfraccion.CONFIRMADA,
                    4
                )
            )
        );

        DashboardDto dashboard = servicio.obtener(params);

        InfraccionesTipoDto desvio = tipo(dashboard, "DESVIO_DE_RUTA");
        assertEquals(4, desvio.detectadas());
        assertEquals(1, desvio.confirmadas());
        assertEquals(1, desvio.desestimadas());
        assertEquals(2, desvio.enProceso());
        assertEquals(0.25, desvio.tasaConfirmacion());
        assertNull(
            tipo(dashboard, "EXCESO_DE_CARGA_EXPLICITO").tasaConfirmacion()
        );
        assertEquals(8, dashboard.infracciones().detectadas());
        assertEquals(5, dashboard.infracciones().confirmadas());
        assertEquals(0.625, dashboard.infracciones().tasaConfirmacion());
        assertFalse(dashboard.infracciones().soloConGuia());
    }

    @Test
    void laTasaEsNullSinInfraccionesDetectadas() {
        DashboardDto dashboard = servicio.obtener(params);

        assertEquals(0, dashboard.infracciones().detectadas());
        assertNull(dashboard.infracciones().tasaConfirmacion());
    }

    @Test
    void pasaElTipoDeCargaYLasZonasALasConsultas() {
        params.setTipoCarga(List.of("granel", " PELIGROSA "));
        params.setOrigenLatitud("-32.32");
        params.setOrigenLongitud("-58.08");
        params.setOrigenRadioKm("20");
        params.setDestinoLatitud("-34.9");
        params.setDestinoLongitud("-56.16");
        params.setDestinoRadioKm("25");

        DashboardDto dashboard = servicio.obtener(params);

        ArgumentCaptor<FiltroDashboard> filtro = ArgumentCaptor.forClass(
            FiltroDashboard.class
        );
        verify(servicio.consultas).volumenPorRubro(filtro.capture());
        assertEquals(
            Set.of(TipoCarga.GRANEL, TipoCarga.PELIGROSA),
            filtro.getValue().tiposCarga()
        );
        assertEquals(20000, filtro.getValue().zonaOrigen().radioMetros());
        assertEquals(-34.9, filtro.getValue().zonaDestino().latitud());
        assertEquals(-58.08, dashboard.filtros().zonaOrigen().longitud());
        assertEquals(25, dashboard.filtros().zonaDestino().radioKm());
        assertEquals(
            List.of("GRANEL", "PELIGROSA"),
            dashboard.filtros().tiposCarga()
        );
        assertTrue(dashboard.infracciones().soloConGuia());
    }

    @Test
    void cadaZonaEsOpcional() {
        params.setDestinoLatitud("-34.9");
        params.setDestinoLongitud("-56.16");
        params.setDestinoRadioKm("25");

        DashboardDto dashboard = servicio.obtener(params);

        assertNull(dashboard.filtros().zonaOrigen());
        assertEquals(-56.16, dashboard.filtros().zonaDestino().longitud());
        assertTrue(dashboard.infracciones().soloConGuia());
    }

    @Test
    void todosLosTiposDeCargaEsNoFiltrar() {
        params.setTipoCarga(
            List.of("GENERAL", "GRANEL", "REFRIGERADA", "PELIGROSA")
        );

        DashboardDto dashboard = servicio.obtener(params);

        assertTrue(dashboard.filtros().tiposCarga().isEmpty());
        assertFalse(dashboard.infracciones().soloConGuia());
    }

    @Test
    void rechazaUnTipoDeCargaInexistente() {
        params.setTipoCarga(List.of("LIQUIDA"));

        assertCodigo(CodigoError.TIPO_CARGA_INVALIDO);
    }

    @Test
    void rechazaFechasMalFormadas() {
        params.setDesde("01/10/2026");

        assertCodigo(CodigoError.FECHA_INVALIDA);
    }

    @Test
    void rechazaDesdePosteriorAHasta() {
        params.setDesde("2026-10-02");
        params.setHasta("2026-10-01");

        assertCodigo(CodigoError.RANGO_FECHAS_INVALIDO);
    }

    @Test
    void rechazaUnPeriodoDeMasDeCincoAnios() {
        params.setDesde("2021-10-24");
        params.setHasta("2026-10-25");

        assertCodigo(CodigoError.RANGO_FECHAS_INVALIDO);
    }

    @Test
    void aceptaUnPeriodoDeCincoAniosJustos() {
        params.setDesde("2021-10-25");
        params.setHasta("2026-10-25");

        assertEquals("MES", servicio.obtener(params).granularidad());
    }

    @Test
    void rechazaUnaZonaIncompleta() {
        params.setOrigenLatitud("-34.9");
        params.setOrigenLongitud("-56.16");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenLatitud(null);
        params.setOrigenLongitud(null);
        params.setDestinoRadioKm("10");
        assertCodigo(CodigoError.ZONA_INVALIDA);
    }

    @Test
    void rechazaUnaZonaFueraDeRango() {
        params.setOrigenLatitud("-95");
        params.setOrigenLongitud("-56.16");
        params.setOrigenRadioKm("10");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenLatitud("-34.9");
        params.setOrigenRadioKm("0");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenRadioKm("1001");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenRadioKm("NaN");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenRadioKm("diez");
        assertCodigo(CodigoError.ZONA_INVALIDA);

        params.setOrigenRadioKm("10");
        params.setDestinoLatitud("-34.9");
        params.setDestinoLongitud("-190");
        params.setDestinoRadioKm("10");
        assertCodigo(CodigoError.ZONA_INVALIDA);
    }

    @Test
    void exportaElCsvConNombreSegunElPeriodo() {
        params.setDesde("2026-10-01");
        params.setHasta("2026-10-25");

        DashboardServicioLocal.ArchivoCsv archivo = servicio.exportarCsv(
            params
        );

        assertEquals("dashboard_2026-10-01_2026-10-25.csv", archivo.nombre());
        assertTrue(archivo.contenido().startsWith("﻿seccion;clave;"));
    }

    private void assertCodigo(CodigoError codigo) {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.obtener(params)
        );
        assertEquals(codigo, e.codigo());
    }

    private static FilaInfracciones fila(
        TipoInfraccion tipo,
        EstadoInfraccion estado,
        long cantidad
    ) {
        return new FilaInfracciones(tipo, estado, cantidad);
    }

    private static InfraccionesTipoDto tipo(
        DashboardDto dashboard,
        String tipo
    ) {
        return dashboard
            .infraccionesPorTipo()
            .stream()
            .filter(t -> t.tipo().equals(tipo))
            .findFirst()
            .orElseThrow();
    }
}
