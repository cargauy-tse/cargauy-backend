package uy.carga.tse.logica.tracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaTrackingDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.MatriculaNoIdentificada;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.guia.ViajeDelVehiculo;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.infraccion.ResultadoInfraccion;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

class AuditoriaTrackingJobTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 10, 15);
    private static final String MATRICULA = "SAB1234";

    private static final String TAREA = AuditoriaTrackingJob.TAREA;
    private static final Instant AHORA = Instant.parse("2026-10-16T02:00:00Z");
    private static final Instant ARRIENDO = AHORA.plus(Duration.ofMinutes(30));
    private static final ZoneId ZONA = ZoneId.of("America/Montevideo");
    private static final Duration PERIODO_MAXIMO_VIAJE = Duration.ofHours(48);

    private final AuditoriaTrackingJob job = new AuditoriaTrackingJob();
    private final MutableClock reloj = new MutableClock(AHORA);
    private final EjecucionTarea marca = new EjecucionTarea();
    private final Vehiculo vehiculo = conId(new Vehiculo());

    @BeforeEach
    void preparar() {
        job.eventosTrackingRepositorio = mock(EventosTrackingRepositorio.class);
        job.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        job.guiaRepositorio = mock(GuiaRepositorio.class);
        job.matriculaNoIdentificadaRepositorio = mock(
            MatriculaNoIdentificadaRepositorio.class
        );
        job.infraccionServicio = mock(InfraccionServicioLocal.class);
        job.ejecucionRepositorio = mock(EjecucionTareaRepositorio.class);
        job.configuracionRepositorio = mock(ConfiguracionRepositorio.class);
        job.reloj = reloj;

        marca.setNombre(TAREA);
        when(job.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)).thenReturn(
            1
        );
        when(job.ejecucionRepositorio.porNombre(TAREA)).thenReturn(
            Optional.of(marca)
        );
        when(job.infraccionServicio.registrar(any())).thenReturn(
            new ResultadoInfraccion(UUID.randomUUID(), true)
        );
        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setPeriodoMaximoViaje(PERIODO_MAXIMO_VIAJE);
        when(job.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
        vehiculo.setMatricula(MATRICULA);
    }

    private void conActividad(MatriculaConActividad... actividad) {
        when(
            job.eventosTrackingRepositorio.porMatricula(any(), any())
        ).thenReturn(List.of(actividad));
    }

    private void conViajes(UUID vehiculoId, ViajeDelVehiculo... viajes) {
        when(
            job.guiaRepositorio.viajesDelDia(
                eq(vehiculoId),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(List.of(viajes));
    }

    private static ViajeDelVehiculo viajeDe(String inicio, String fin) {
        return new ViajeDelVehiculo(
            UUID.randomUUID(),
            Instant.parse(inicio),
            fin == null ? null : Instant.parse(fin)
        );
    }

    private void conPosiciones(PosicionTracking... posiciones) {
        when(
            job.eventosTrackingRepositorio.posiciones(
                MATRICULA,
                FECHA.atStartOfDay(ZONA).toInstant(),
                FECHA.plusDays(1).atStartOfDay(ZONA).toInstant().minusMillis(1)
            )
        ).thenReturn(List.of(posiciones));
    }

    @Test
    void posicionFueraDelViajeDelMismoDiaGeneraViajeSinGuia() {
        Instant dentro = Instant.parse("2026-10-15T12:00:00Z");
        Instant fuera = Instant.parse("2026-10-15T23:00:00Z");
        conPosiciones(
            new PosicionTracking(dentro, -56.2, -34.8),
            new PosicionTracking(fuera, -56.3, -34.9)
        );
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 2));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(
            vehiculo.getId(),
            viajeDe("2026-10-15T11:00:00Z", "2026-10-15T13:00:00Z")
        );

        job.auditar();

        ArgumentCaptor<NuevaInfraccion> captor = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(job.infraccionServicio).registrar(captor.capture());
        assertEquals(TipoInfraccion.VIAJE_SIN_GUIA, captor.getValue().tipo());
        assertEquals(
            List.of(
                Map.of(
                    "matricula",
                    MATRICULA,
                    "timestamp",
                    fuera.toString(),
                    "ubicacion",
                    Map.of("latitud", -34.9, "longitud", -56.3)
                )
            ),
            captor.getValue().evidencia().get("eventosTracking")
        );
    }

    @Test
    void posicionesDentroDeAlgunViajeDelDiaNoGeneranViajeSinGuia() {
        PermisoNacionalDeCirculacion permiso =
            new PermisoNacionalDeCirculacion();
        permiso.setFechaVencimiento(FECHA.plusDays(30));
        InspeccionTecnicaVehicular itv = new InspeccionTecnicaVehicular();
        itv.setFechaVencimiento(FECHA.plusDays(30));
        vehiculo.setPermisoNacionalDeCirculacion(permiso);
        vehiculo.setInspeccionTecnicaVehicular(itv);
        conPosiciones(
            new PosicionTracking(
                Instant.parse("2026-10-15T12:00:00Z"),
                -56.2,
                -34.8
            ),
            new PosicionTracking(
                Instant.parse("2026-10-15T20:00:00Z"),
                -56.3,
                -34.9
            )
        );
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 2));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(
            vehiculo.getId(),
            viajeDe("2026-10-15T11:00:00Z", "2026-10-15T13:00:00Z"),
            viajeDe("2026-10-15T19:00:00Z", null)
        );

        job.auditar();

        verify(job.infraccionServicio, never()).registrar(any());
    }

    @Test
    void viajeEnCursoSinFinSoloCubreHastaElPeriodoMaximo() {
        Instant fuera = Instant.parse("2026-10-15T13:00:01Z");
        conPosiciones(new PosicionTracking(fuera, -56.2, -34.8));
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 1));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        // Empezo hace mas del periodo maximo (48 h) antes de la posicion
        conViajes(vehiculo.getId(), viajeDe("2026-10-13T13:00:00Z", null));

        job.auditar();

        ArgumentCaptor<NuevaInfraccion> captor = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(job.infraccionServicio).registrar(captor.capture());
        assertEquals(TipoInfraccion.VIAJE_SIN_GUIA, captor.getValue().tipo());
    }

    @Test
    void matriculaSinVehiculoQuedaComoNoIdentificada() {
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 42));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.empty()
        );
        when(
            job.matriculaNoIdentificadaRepositorio.porMatricula(MATRICULA)
        ).thenReturn(Optional.empty());

        job.auditar();

        ArgumentCaptor<MatriculaNoIdentificada> captor =
            ArgumentCaptor.forClass(MatriculaNoIdentificada.class);
        verify(job.matriculaNoIdentificadaRepositorio).insert(captor.capture());
        assertEquals(MATRICULA, captor.getValue().getMatricula());
        assertEquals(42, captor.getValue().getCantidadEventos());
        verify(job.infraccionServicio, never()).registrar(any());
    }

    @Test
    void vehiculoSinGuiaGeneraViajeSinGuia() {
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 10));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId());

        job.auditar();

        verify(job.infraccionServicio).registrar(
            new NuevaInfraccion(
                TipoInfraccion.VIAJE_SIN_GUIA,
                null,
                vehiculo.getId(),
                NuevaInfraccion.clave(
                    TipoInfraccion.VIAJE_SIN_GUIA,
                    MATRICULA,
                    FECHA
                ),
                Map.of(
                    "matricula",
                    MATRICULA,
                    "fecha",
                    FECHA.toString(),
                    "cantidadEventosTracking",
                    10L,
                    "eventosTracking",
                    List.of()
                )
            )
        );
    }

    @Test
    void vehiculoConGuiaYPermisoVencidoGeneraSinHabilitacion() {
        ViajeDelVehiculo viaje = viajeDe("2026-10-15T12:00:00Z", null);
        PermisoNacionalDeCirculacion permiso =
            new PermisoNacionalDeCirculacion();
        permiso.setFechaVencimiento(FECHA.minusDays(1));
        InspeccionTecnicaVehicular itv = new InspeccionTecnicaVehicular();
        itv.setFechaVencimiento(FECHA.plusDays(30));
        vehiculo.setPermisoNacionalDeCirculacion(permiso);
        vehiculo.setInspeccionTecnicaVehicular(itv);

        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 5));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId(), viaje);

        job.auditar();

        ArgumentCaptor<NuevaInfraccion> captor = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(job.infraccionServicio).registrar(captor.capture());
        assertEquals(
            TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
            captor.getValue().tipo()
        );
        assertEquals(
            NuevaInfraccion.clave(
                TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
                viaje.guiaId()
            ),
            captor.getValue().claveHecho()
        );
        Map<String, Object> evidencia = captor.getValue().evidencia();
        assertEquals(
            FECHA.minusDays(1).toString(),
            evidencia.get("vencimientoPermisoNacionalDeCirculacion")
        );
        assertEquals(
            false,
            evidencia.get("permisoNacionalDeCirculacionVigente")
        );
        assertEquals(
            FECHA.plusDays(30).toString(),
            evidencia.get("vencimientoInspeccionTecnicaVehicular")
        );
        assertEquals(true, evidencia.get("inspeccionTecnicaVehicularVigente"));
        assertEquals(false, evidencia.containsKey("guiaId"));
        assertEquals(false, evidencia.containsKey("fechaGuia"));
        assertEquals(5L, evidencia.get("cantidadEventosTracking"));
        assertEquals(List.of(), evidencia.get("eventosTracking"));
    }

    @Test
    void sinHabilitacionGuardaLosEventosDeTrackingDelDia() {
        ViajeDelVehiculo viaje = viajeDe(
            "2026-10-15T12:00:00Z",
            "2026-10-15T18:00:00Z"
        );
        Instant cuando = Instant.parse("2026-10-15T15:00:00Z");
        when(
            job.eventosTrackingRepositorio.posiciones(
                MATRICULA,
                FECHA.atStartOfDay(ZONA).toInstant(),
                FECHA.plusDays(1).atStartOfDay(ZONA).toInstant().minusMillis(1)
            )
        ).thenReturn(List.of(new PosicionTracking(cuando, -56.2, -34.8)));
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 1));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId(), viaje);

        job.auditar();

        ArgumentCaptor<NuevaInfraccion> captor = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(job.infraccionServicio).registrar(captor.capture());
        assertEquals(
            TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
            captor.getValue().tipo()
        );
        assertEquals(
            List.of(
                Map.of(
                    "matricula",
                    MATRICULA,
                    "timestamp",
                    cuando.toString(),
                    "ubicacion",
                    Map.of("latitud", -34.8, "longitud", -56.2)
                )
            ),
            captor.getValue().evidencia().get("eventosTracking")
        );
    }

    @Test
    void viajeSinGuiaGuardaLosEventosDeTrackingDelDia() {
        Instant cuando = Instant.parse("2026-10-15T15:00:00Z");
        when(
            job.eventosTrackingRepositorio.posiciones(
                MATRICULA,
                FECHA.atStartOfDay(ZONA).toInstant(),
                FECHA.plusDays(1).atStartOfDay(ZONA).toInstant().minusMillis(1)
            )
        ).thenReturn(List.of(new PosicionTracking(cuando, -56.2, -34.8)));
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 1));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId());

        job.auditar();

        ArgumentCaptor<NuevaInfraccion> captor = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(job.infraccionServicio).registrar(captor.capture());
        assertEquals(
            List.of(
                Map.of(
                    "matricula",
                    MATRICULA,
                    "timestamp",
                    cuando.toString(),
                    "ubicacion",
                    Map.of("latitud", -34.8, "longitud", -56.2)
                )
            ),
            captor.getValue().evidencia().get("eventosTracking")
        );
    }

    @Test
    void vehiculoConGuiaYPermisosVigentesNoGeneraInfraccion() {
        ViajeDelVehiculo viaje = viajeDe(
            "2026-10-15T12:00:00Z",
            "2026-10-15T18:00:00Z"
        );
        PermisoNacionalDeCirculacion permiso =
            new PermisoNacionalDeCirculacion();
        permiso.setFechaVencimiento(FECHA.plusDays(30));
        InspeccionTecnicaVehicular itv = new InspeccionTecnicaVehicular();
        itv.setFechaVencimiento(FECHA.plusDays(30));
        vehiculo.setPermisoNacionalDeCirculacion(permiso);
        vehiculo.setInspeccionTecnicaVehicular(itv);

        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 5));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId(), viaje);

        job.auditar();

        verify(job.infraccionServicio, never()).registrar(any());
    }

    @Test
    void auditarFechaUsaElRangoDelDiaEnMontevideoYLaCotaDelPeriodoMaximoViaje() {
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 5));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId());

        job.auditar();

        Instant inicioDia = FECHA.atStartOfDay(ZONA).toInstant();
        Instant finDia = FECHA.plusDays(1).atStartOfDay(ZONA).toInstant();
        verify(job.guiaRepositorio).viajesDelDia(
            vehiculo.getId(),
            Set.of(EstadoGuia.EN_CURSO, EstadoGuia.FINALIZADA),
            inicioDia,
            finDia,
            inicioDia.minus(PERIODO_MAXIMO_VIAJE)
        );
    }

    @Test
    void sinConfiguracionNoAcotaLosViajesEnCursoSinFin() {
        when(job.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 5));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId());

        job.auditar();

        verify(job.guiaRepositorio).viajesDelDia(
            eq(vehiculo.getId()),
            any(),
            any(),
            any(),
            eq(Instant.EPOCH)
        );
    }

    @Test
    void unErrorEnUnaMatriculaNoFrenaLasDemas() {
        String otraMatricula = "SAB5678";
        Vehiculo otroVehiculo = conId(new Vehiculo());
        otroVehiculo.setMatricula(otraMatricula);

        conActividad(
            new MatriculaConActividad(MATRICULA, Set.of(FECHA), 1),
            new MatriculaConActividad(otraMatricula, Set.of(FECHA), 1)
        );
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenThrow(
            new IllegalStateException("falla")
        );
        when(job.vehiculoRepositorio.porMatricula(otraMatricula)).thenReturn(
            Optional.of(otroVehiculo)
        );
        conViajes(otroVehiculo.getId());

        job.auditar();

        verify(job.infraccionServicio).registrar(
            new NuevaInfraccion(
                TipoInfraccion.VIAJE_SIN_GUIA,
                null,
                otroVehiculo.getId(),
                NuevaInfraccion.clave(
                    TipoInfraccion.VIAJE_SIN_GUIA,
                    otraMatricula,
                    FECHA
                ),
                Map.of(
                    "matricula",
                    otraMatricula,
                    "fecha",
                    FECHA.toString(),
                    "cantidadEventosTracking",
                    1L,
                    "eventosTracking",
                    List.of()
                )
            )
        );
        // Un error en una matricula no evita que la corrida se de por
        // completa: el margen de solapamiento la vuelve a cubrir manana
        verify(job.ejecucionRepositorio).finalizar(TAREA, AHORA, ARRIENDO);
    }

    @Test
    void primeraCorridaUsaVentanaPorDefecto() {
        conActividad();

        job.auditar();

        verify(job.eventosTrackingRepositorio).porMatricula(
            AHORA.minus(AuditoriaTrackingJob.VENTANA_PRIMERA_CORRIDA),
            AHORA
        );
    }

    @Test
    void retomaDesdeElCheckpointMenosElMargenDeSolapamiento() {
        marca.setUltimaEjecucion(Instant.parse("2026-10-15T20:00:00Z"));
        conActividad();

        job.auditar();

        verify(job.eventosTrackingRepositorio).porMatricula(
            Instant.parse("2026-10-15T20:00:00Z").minus(
                AuditoriaTrackingJob.MARGEN_SOLAPAMIENTO
            ),
            AHORA
        );
    }

    @Test
    void laCorridaCompletaMueveElCheckpointAlInicioDeLaCorrida() {
        conActividad();

        job.auditar();

        verify(job.ejecucionRepositorio).finalizar(TAREA, AHORA, ARRIENDO);
        verify(job.ejecucionRepositorio, never()).liberar(any(), any());
    }

    @Test
    void noCorreSiOtraInstanciaTieneLaTarea() {
        when(job.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)).thenReturn(
            0
        );

        job.auditar();

        verify(job.eventosTrackingRepositorio, never()).porMatricula(
            any(),
            any()
        );
        verify(job.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
        verify(job.ejecucionRepositorio, never()).liberar(any(), any());
    }

    @Test
    void siFallaLaLecturaDeMongoLiberaSinMoverElCheckpointYNoDejaEscaparLaExcepcion() {
        when(
            job.eventosTrackingRepositorio.porMatricula(any(), any())
        ).thenThrow(new IllegalStateException("mongo caido"));

        // Si la excepcion escapara, el propio test fallaria aca
        job.programado();

        verify(job.ejecucionRepositorio).liberar(TAREA, ARRIENDO);
        verify(job.ejecucionRepositorio, never()).finalizar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void ejecutarAManoDevuelveElResumenDeLaCorrida() {
        conActividad(new MatriculaConActividad(MATRICULA, Set.of(FECHA), 10));
        when(job.vehiculoRepositorio.porMatricula(MATRICULA)).thenReturn(
            Optional.of(vehiculo)
        );
        conViajes(vehiculo.getId());

        ResultadoAuditoriaTrackingDto r = job.ejecutar();

        assertEquals(
            new ResultadoAuditoriaTrackingDto(
                AHORA.minus(AuditoriaTrackingJob.VENTANA_PRIMERA_CORRIDA),
                AHORA,
                1,
                1,
                0,
                0
            ),
            r
        );
        verify(job.ejecucionRepositorio).finalizar(TAREA, AHORA, ARRIENDO);
    }

    @Test
    void ejecutarAManoMientrasYaSeEstaEjecutandoSeIgnoraConConflicto() {
        when(job.ejecucionRepositorio.tomar(TAREA, AHORA, ARRIENDO)).thenReturn(
            0
        );

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            job.ejecutar()
        );

        assertEquals(CodigoError.TAREA_EN_EJECUCION, e.codigo());
        verify(job.eventosTrackingRepositorio, never()).porMatricula(
            any(),
            any()
        );
    }
}
