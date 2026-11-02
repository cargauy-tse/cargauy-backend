package uy.carga.tse.logica.pesaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaPesajeDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.infraccion.ResultadoInfraccion;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.vehiculo.PesoVehiculo;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

class AuditoriaPesajeTest {

    // 12:00 en Uruguay
    private static final Instant AHORA = Instant.parse("2026-10-16T15:00:00Z");
    private static final Instant ARRIENDO = AHORA.plus(Duration.ofMinutes(30));
    private static final LocalDate HOY = LocalDate.of(2026, 10, 16);
    private static final LocalDate AYER = LocalDate.of(2026, 10, 15);
    private static final String TAREA = AuditoriaPesaje.TAREA;

    private final AuditoriaPesaje auditoria = new AuditoriaPesaje();
    private final MutableClock reloj = new MutableClock(AHORA);
    private final EjecucionTarea marca = new EjecucionTarea();
    // Tara 9000 + capacidad 28000 con 1400 kg de tolerancia: maximo 38400 kg
    private final PesoVehiculo sab = new PesoVehiculo(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "SAB1234",
        new BigDecimal("9000.000"),
        new BigDecimal("28000.000")
    );
    private final List<NuevaInfraccion> registradas = new ArrayList<>();

    @BeforeEach
    void preparar() {
        auditoria.balanzas = mock(SistemaBalanzas.class);
        auditoria.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        auditoria.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        auditoria.ejecucionRepositorio = mock(EjecucionTareaRepositorio.class);
        auditoria.infraccionServicio = mock(InfraccionServicioLocal.class);
        auditoria.reloj = reloj;
        auditoria.config = BalanzasConfig.fromLookup(clave -> null);

        marca.setNombre(TAREA);
        when(
            auditoria.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)
        ).thenReturn(1);
        when(auditoria.ejecucionRepositorio.porNombre(TAREA)).thenReturn(
            Optional.of(marca)
        );
        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setToleranciaExcesoCarga(new BigDecimal("1400.000"));
        when(auditoria.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
        when(auditoria.vehiculoRepositorio.pesosPorMatricula(any())).thenReturn(
            List.of(sab)
        );
        when(auditoria.infraccionServicio.registrar(any())).thenAnswer(inv -> {
            registradas.add(inv.getArgument(0));
            return new ResultadoInfraccion(UUID.randomUUID(), true);
        });
    }

    private void pesajes(Pesaje... pesajes) {
        when(auditoria.balanzas.pesajes(any(), any())).thenReturn(
            List.of(pesajes)
        );
    }

    private static Pesaje pesaje(String matricula, String instante, int peso) {
        return new Pesaje(
            matricula,
            Instant.parse(instante),
            BigDecimal.valueOf(peso)
        );
    }

    @Test
    void registraElExcesoDeCargaConElPesajeMasPesadoDelDia() {
        pesajes(
            pesaje("SAB1234", "2026-10-15T13:00:00Z", 39000),
            pesaje("SAB1234", "2026-10-15T17:00:00Z", 40250),
            pesaje("SAB1234", "2026-10-15T20:00:00Z", 31500)
        );

        AuditoriaPesaje.Resultado r = auditoria.auditar().orElseThrow();

        assertEquals(1, r.excesos());
        assertEquals(0, r.errores());
        assertEquals(1, registradas.size());
        NuevaInfraccion infraccion = registradas.get(0);
        assertEquals(
            TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
            infraccion.tipo()
        );
        assertEquals(sab.id(), infraccion.vehiculoId());
        assertEquals(sab.empresaId(), infraccion.empresaId());
        assertEquals(
            "EXCESO_DE_CARGA_EXPLICITO:SAB1234:2026-10-15",
            infraccion.claveHecho()
        );
        Map<String, Object> evidencia = infraccion.evidencia();
        assertEquals("SAB1234", evidencia.get("matricula"));
        assertEquals("2026-10-15T17:00:00Z", evidencia.get("fechaPesaje"));
        assertEquals(new BigDecimal("40250"), evidencia.get("pesoRegistrado"));
        assertEquals(new BigDecimal("9000.000"), evidencia.get("pesoVehiculo"));
        assertEquals(new BigDecimal("28000.000"), evidencia.get("capacidad"));
        assertEquals(new BigDecimal("1400.000"), evidencia.get("toleranciaKg"));
        assertEquals(
            new BigDecimal("38400.000"),
            evidencia.get("pesoMaximoPermitido")
        );
        assertEquals(new BigDecimal("1850.000"), evidencia.get("exceso"));
    }

    @Test
    void noRegistraSiElPesoNoSuperaElMaximoPermitido() {
        pesajes(pesaje("SAB1234", "2026-10-15T13:00:00Z", 38400));

        AuditoriaPesaje.Resultado r = auditoria.auditar().orElseThrow();

        assertEquals(0, r.excesos());
        verify(auditoria.infraccionServicio, never()).registrar(any());
    }

    @Test
    void registraUnaInfraccionPorDiaEnHoraDeUruguay() {
        pesajes(
            // 23:30 del 15 y 00:30 del 16 en Uruguay
            pesaje("SAB1234", "2026-10-16T02:30:00Z", 40000),
            pesaje("SAB1234", "2026-10-16T03:30:00Z", 41000)
        );

        auditoria.auditar();

        assertEquals(
            List.of(
                "EXCESO_DE_CARGA_EXPLICITO:SAB1234:2026-10-15",
                "EXCESO_DE_CARGA_EXPLICITO:SAB1234:2026-10-16"
            ),
            registradas.stream().map(NuevaInfraccion::claveHecho).toList()
        );
    }

    @Test
    void reprocesarElMismoDiaDaLaMismaClaveDelHecho() {
        pesajes(pesaje("SAB1234", "2026-10-15T13:00:00Z", 39000));
        auditoria.auditar();
        // Mas tarde aparece un pesaje mas pesado el mismo dia
        reloj.advance(Duration.ofHours(1));
        when(
            auditoria.ejecucionRepositorio.tomar(eq(TAREA), any(), any())
        ).thenReturn(1);
        pesajes(
            pesaje("sab1234 ", "2026-10-15T13:00:00Z", 39000),
            pesaje("SAB1234", "2026-10-15T21:00:00Z", 45000)
        );
        auditoria.auditar();

        assertEquals(2, registradas.size());
        assertEquals(
            registradas.get(0).claveHecho(),
            registradas.get(1).claveHecho()
        );
    }

    @Test
    void ignoraLasMatriculasQueNoSonDeNingunVehiculo() {
        pesajes(
            pesaje("SBA9999", "2026-10-15T13:00:00Z", 90000),
            pesaje("SBA9999", "2026-10-14T13:00:00Z", 90000),
            pesaje("SAB1234", "2026-10-15T13:00:00Z", 30000)
        );

        AuditoriaPesaje.Resultado r = auditoria.auditar().orElseThrow();

        assertEquals(3, r.pesajes());
        assertEquals(1, r.sinVehiculo());
        assertEquals(0, r.excesos());
        verify(auditoria.vehiculoRepositorio).pesosPorMatricula(
            argThat(m -> m.size() == 2 && m.contains("SBA9999"))
        );
    }

    @Test
    void laPrimeraCorridaAuditaLosDiasInicialesYGuardaSuInicio() {
        pesajes();

        AuditoriaPesaje.Resultado r = auditoria.auditar().orElseThrow();

        assertEquals(HOY.minusDays(7), r.desde());
        assertEquals(HOY, r.hasta());
        verify(auditoria.balanzas).pesajes(HOY.minusDays(7), HOY);
        verify(auditoria.ejecucionRepositorio).finalizar(
            TAREA,
            AHORA,
            ARRIENDO
        );
        verify(auditoria.ejecucionRepositorio, never()).liberar(any(), any());
    }

    @Test
    void retomaDesdeElDiaAnteriorAlDeLaUltimaEjecucion() {
        marca.setUltimaEjecucion(Instant.parse("2026-10-16T14:00:00Z"));
        pesajes();

        auditoria.auditar();

        verify(auditoria.balanzas).pesajes(AYER, HOY);
    }

    @Test
    void noCorreSiOtraInstanciaTieneLaTarea() {
        when(
            auditoria.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)
        ).thenReturn(0);

        assertTrue(auditoria.auditar().isEmpty());

        verify(auditoria.balanzas, never()).pesajes(any(), any());
        verify(auditoria.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
        verify(auditoria.ejecucionRepositorio, never()).liberar(any(), any());
    }

    @Test
    void siLasBalanzasNoRespondenLiberaSinMoverLaUltimaEjecucion() {
        when(auditoria.balanzas.pesajes(any(), any())).thenThrow(
            new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "caido"
            )
        );

        assertThrows(ServicioNoDisponibleException.class, () ->
            auditoria.auditar()
        );

        verify(auditoria.ejecucionRepositorio).liberar(TAREA, ARRIENDO);
        verify(auditoria.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void sinConfiguracionNoConsultaLasBalanzas() {
        when(auditoria.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );

        assertThrows(RecursoNoEncontradoException.class, () ->
            auditoria.auditar()
        );

        verify(auditoria.balanzas, never()).pesajes(any(), any());
        verify(auditoria.ejecucionRepositorio).liberar(TAREA, ARRIENDO);
    }

    @Test
    void siFallaUnRegistroSigueConLosDemasYNoAvanzaLaUltimaEjecucion() {
        PesoVehiculo otro = new PesoVehiculo(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "ABC1000",
            new BigDecimal("8000"),
            new BigDecimal("20000")
        );
        when(auditoria.vehiculoRepositorio.pesosPorMatricula(any())).thenReturn(
            List.of(otro, sab)
        );
        when(
            auditoria.infraccionServicio.registrar(
                argThat(n -> n != null && n.vehiculoId().equals(otro.id()))
            )
        ).thenThrow(
            new ValidacionNegocioException(CodigoError.DATOS_INVALIDOS, "x")
        );
        pesajes(
            pesaje("ABC1000", "2026-10-15T13:00:00Z", 50000),
            pesaje("SAB1234", "2026-10-15T13:00:00Z", 50000)
        );

        AuditoriaPesaje.Resultado r = auditoria.auditar().orElseThrow();

        assertEquals(2, r.excesos());
        assertEquals(1, r.errores());
        verify(auditoria.infraccionServicio).registrar(
            argThat(n -> n != null && n.vehiculoId().equals(sab.id()))
        );
        verify(auditoria.ejecucionRepositorio).liberar(TAREA, ARRIENDO);
        verify(auditoria.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void laCorridaProgramadaNoDejaEscaparLasExcepciones() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        when(auditoria.balanzas.pesajes(any(), any())).thenThrow(
            new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "caido"
            )
        );

        auditoria.programado();

        verify(auditoria.ejecucionRepositorio).liberar(TAREA, ARRIENDO);
    }

    @Test
    void laCorridaProgramadaNoHaceNadaSinSistemaDeBalanzas() {
        when(auditoria.balanzas.configurado()).thenReturn(false);

        auditoria.programado();

        verify(auditoria.ejecucionRepositorio, never()).tomar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void ejecutarAManoDevuelveElResumenDeLaCorrida() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        pesajes(pesaje("SAB1234", "2026-10-15T17:00:00Z", 40250));

        ResultadoAuditoriaPesajeDto r = auditoria.ejecutar();

        assertEquals(
            new ResultadoAuditoriaPesajeDto(HOY.minusDays(7), HOY, 1, 0, 1, 0),
            r
        );
        verify(auditoria.ejecucionRepositorio).finalizar(
            TAREA,
            AHORA,
            ARRIENDO
        );
    }

    @Test
    void ejecutarAManoMientrasYaSeEstaEjecutandoSeIgnoraConConflicto() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        when(
            auditoria.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)
        ).thenReturn(0);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            auditoria.ejecutar()
        );

        assertEquals(CodigoError.TAREA_EN_EJECUCION, e.codigo());
        verify(auditoria.balanzas, never()).pesajes(any(), any());
    }

    @Test
    void ejecutarAManoSinSistemaDeBalanzasNoCorre() {
        when(auditoria.balanzas.configurado()).thenReturn(false);

        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> auditoria.ejecutar()
        );

        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
        verify(auditoria.ejecucionRepositorio, never()).tomar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void elMaximoPermitidoAplicaLaToleranciaSobreLaCapacidad() {
        assertEquals(
            new BigDecimal("38400.000"),
            AuditoriaPesaje.pesoMaximoPermitido(sab, new BigDecimal("1400"))
        );
        assertEquals(
            new BigDecimal("37000.000"),
            AuditoriaPesaje.pesoMaximoPermitido(sab, BigDecimal.ZERO)
        );
    }
}
