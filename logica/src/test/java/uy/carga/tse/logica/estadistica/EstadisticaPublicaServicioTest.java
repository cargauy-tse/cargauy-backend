package uy.carga.tse.logica.estadistica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.publico.CeldaEstadisticaDto;
import uy.carga.tse.datatypes.publico.EstadisticasPublicasDto;
import uy.carga.tse.datatypes.publico.TablaEstadisticaDto;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.entidades.enums.TipoInfraccion;

class EstadisticaPublicaServicioTest {

    // 1/10/2026 a las 02:00 UTC: en Uruguay todavia es el 30/9
    private static final Instant AHORA = Instant.parse("2026-10-01T02:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 9, 30);
    private static final LocalDate DESDE = LocalDate.of(2025, 10, 1);
    private static final Instant DESDE_INSTANTE = Instant.parse(
        "2025-10-01T03:00:00Z"
    );

    private final EstadisticaPublicaServicio servicio =
        new EstadisticaPublicaServicio();
    private final List<FilaEmpresaPublica> empresas = new ArrayList<>();
    private final List<FilaViajeMensualPublica> viajesPorMes =
        new ArrayList<>();
    private final List<FilaViajeTipoCargaPublica> viajesPorTipoCarga =
        new ArrayList<>();
    private final List<FilaInfraccionPublica> infracciones = new ArrayList<>();

    @BeforeEach
    void preparar() {
        servicio.repositorio = mock(EstadisticaRepositorio.class);
        servicio.reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
        when(servicio.repositorio.empresasActivas()).thenReturn(empresas);
        when(
            servicio.repositorio.viajesPorMes(EstadoGuia.FINALIZADA, DESDE, HOY)
        ).thenReturn(viajesPorMes);
        when(
            servicio.repositorio.viajesPorTipoCarga(
                EstadoGuia.FINALIZADA,
                DESDE,
                HOY
            )
        ).thenReturn(viajesPorTipoCarga);
        when(
            servicio.repositorio.infracciones(
                EstadoInfraccion.CONFIRMADA,
                DESDE_INSTANTE
            )
        ).thenReturn(infracciones);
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
    void usaLosUltimosDoceMesesEnHoraDeUruguay() {
        EstadisticasPublicasDto e = servicio.obtener();

        assertEquals(5, e.umbralEmpresas());
        assertEquals(DESDE, e.desde());
        assertEquals(HOY, e.hasta());
        assertEquals(AHORA, e.generadoEn());
        List<String> meses = e
            .viajesPorMes()
            .filas()
            .stream()
            .map(CeldaEstadisticaDto::clave)
            .toList();
        assertEquals(12, meses.size());
        assertEquals("2025-10", meses.get(0));
        assertEquals("2026-09", meses.get(11));
    }

    @Test
    void agrupaLasEmpresasPorRubro() {
        for (int i = 0; i < 6; i++) {
            empresas.add(
                new FilaEmpresaPublica(
                    UUID.randomUUID(),
                    Rubro.FORESTAL,
                    2L,
                    new BigDecimal("30000")
                )
            );
        }
        for (int i = 0; i < 5; i++) {
            empresas.add(
                new FilaEmpresaPublica(
                    UUID.randomUUID(),
                    Rubro.ALIMENTOS,
                    0L,
                    null
                )
            );
        }

        EstadisticasPublicasDto e = servicio.obtener();

        CeldaEstadisticaDto forestal = fila(e.empresasPorRubro(), "FORESTAL");
        assertFalse(forestal.suprimida());
        assertEquals(6L, forestal.empresas());
        assertEquals(12L, forestal.cantidad());
        assertEquals(new BigDecimal("180000"), forestal.valor());
        assertEquals(0L, fila(e.empresasPorRubro(), "OTRO").empresas());
        assertEquals(11L, e.empresasPorRubro().total().empresas());
    }

    @Test
    void sumaLosViajesPorMesYPorTipoDeCarga() {
        for (int i = 0; i < 5; i++) {
            UUID empresa = UUID.randomUUID();
            viajesPorMes.add(
                new FilaViajeMensualPublica(
                    empresa,
                    2026,
                    9,
                    3L,
                    new BigDecimal("1500.5")
                )
            );
            viajesPorTipoCarga.add(
                new FilaViajeTipoCargaPublica(
                    empresa,
                    TipoCarga.GRANEL,
                    2L,
                    new BigDecimal("1000.5")
                )
            );
            viajesPorTipoCarga.add(
                new FilaViajeTipoCargaPublica(
                    empresa,
                    TipoCarga.GENERAL,
                    1L,
                    new BigDecimal("500")
                )
            );
        }

        EstadisticasPublicasDto e = servicio.obtener();

        CeldaEstadisticaDto septiembre = fila(e.viajesPorMes(), "2026-09");
        assertFalse(septiembre.suprimida());
        assertEquals(5L, septiembre.empresas());
        assertEquals(15L, septiembre.cantidad());
        assertEquals(new BigDecimal("7502.5"), septiembre.valor());
        assertEquals(0L, fila(e.viajesPorMes(), "2026-08").cantidad());
        assertEquals(10L, fila(e.viajesPorTipoCarga(), "GRANEL").cantidad());
        assertEquals(5L, fila(e.viajesPorTipoCarga(), "GENERAL").cantidad());
    }

    @Test
    void cuentaLasInfraccionesConfirmadasPorTipoSinValor() {
        for (int i = 0; i < 5; i++) {
            infracciones.add(
                new FilaInfraccionPublica(
                    UUID.randomUUID(),
                    TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                    3L
                )
            );
        }

        EstadisticasPublicasDto e = servicio.obtener();

        CeldaEstadisticaDto exceso = fila(
            e.infraccionesPorTipo(),
            "EXCESO_DE_CARGA_EXPLICITO"
        );
        assertEquals(15L, exceso.cantidad());
        assertNull(exceso.valor());
    }

    @Test
    void noVuelveAConsultarLaBaseEntreRecalculos() {
        EstadisticasPublicasDto primera = servicio.obtener();
        EstadisticasPublicasDto segunda = servicio.obtener();

        assertSame(primera, segunda);
        verify(servicio.repositorio, times(1)).empresasActivas();
    }

    @Test
    void recalcularReemplazaLoQueSeSirve() {
        EstadisticasPublicasDto anterior = servicio.obtener();
        Instant despues = AHORA.plusSeconds(300);
        servicio.reloj = Clock.fixed(despues, ZoneOffset.UTC);

        servicio.recalcular();

        assertNotSame(anterior, servicio.obtener());
        assertEquals(despues, servicio.obtener().generadoEn());
        verify(servicio.repositorio, times(2)).empresasActivas();
    }

    @Test
    void siFallaElRecalculoSigueSirviendoElAnterior() {
        EstadisticasPublicasDto anterior = servicio.obtener();
        when(servicio.repositorio.empresasActivas()).thenThrow(
            new IllegalStateException("base caida")
        );

        servicio.recalcular();

        assertSame(anterior, servicio.obtener());
    }

    @Test
    void siFallaElPrimerCalculoElSiguientePedidoReintenta() {
        when(servicio.repositorio.empresasActivas())
            .thenThrow(new IllegalStateException("base caida"))
            .thenReturn(empresas);

        assertThrows(IllegalStateException.class, servicio::obtener);

        assertEquals(AHORA, servicio.obtener().generadoEn());
    }
}
