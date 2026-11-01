package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.RutaGuia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.guia.RutaGuiaRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;
import uy.carga.tse.logica.tracking.PosicionTracking;

class AuditoriaRutaViajeTest {

    private static final Instant INICIO = Instant.parse("2026-10-20T11:00:00Z");
    private static final Instant FIN = Instant.parse("2026-10-20T15:00:00Z");

    // Montevideo -> Canelones, aproximadamente sobre la ruta 5
    private static final LineString TRAZADO =
        new GeometryFactory().createLineString(new Coordinate[] {
            new Coordinate(-56.1645, -34.9011),
            new Coordinate(-56.2840, -34.5228),
        });

    // Sobre la ruta
    private static final PosicionTracking EN_RUTA = new PosicionTracking(
        Instant.parse("2026-10-20T12:00:00Z"),
        -56.1645,
        -34.9011
    );
    // ~1 km al este de la ruta
    private static final PosicionTracking A_UN_KM = new PosicionTracking(
        Instant.parse("2026-10-20T13:00:00Z"),
        -56.2130,
        -34.7120
    );

    private final AuditoriaRutaViaje auditoria = new AuditoriaRutaViaje();
    private final Guia guia = conId(new Guia());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final EventoInicio inicio = conId(new EventoInicio());
    private final EventoFin fin = conId(new EventoFin());
    private final RutaGuia ruta = new RutaGuia();
    private final ConfiguracionSistema configuracion =
        new ConfiguracionSistema();
    private ViajeFinalizado mensaje;

    @BeforeEach
    void preparar() {
        auditoria.viajes = mock(ViajesAuditables.class);
        auditoria.rutaRepositorio = mock(RutaGuiaRepositorio.class);
        auditoria.trackingRepositorio = mock(EventosTrackingRepositorio.class);
        auditoria.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        auditoria.infraccionServicio = mock(InfraccionServicioLocal.class);

        guia.setEmpresa(conId(new Empresa()));
        vehiculo.setMatricula("SAB1234");
        inicio.setTimestamp(INICIO);
        fin.setTimestamp(FIN);
        ruta.setTrazado(TRAZADO);
        configuracion.setToleranciaDesvioRuta(new BigDecimal("500"));
        mensaje = new ViajeFinalizado(guia.getId(), fin.getId());

        when(auditoria.viajes.cargar(mensaje)).thenReturn(
            Optional.of(
                new ViajeAuditable(
                    guia,
                    vehiculo,
                    inicio,
                    fin,
                    List.of(inicio, fin)
                )
            )
        );
        when(auditoria.rutaRepositorio.findById(guia.getId())).thenReturn(
            Optional.of(ruta)
        );
        when(auditoria.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
    }

    @Test
    void consultaLasPosicionesDelVehiculoEntreElInicioYElFin() {
        when(
            auditoria.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of(EN_RUTA));

        auditoria.auditar(mensaje);

        verify(auditoria.trackingRepositorio).posiciones(
            "SAB1234",
            INICIO,
            FIN
        );
    }

    @Test
    void sinDesvioNoRegistraInfraccion() {
        when(
            auditoria.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of(EN_RUTA));

        auditoria.auditar(mensaje);

        verify(auditoria.infraccionServicio, never()).registrar(any());
    }

    @Test
    void conDesvioRegistraLaInfraccionDeLaGuia() {
        when(
            auditoria.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of(EN_RUTA, A_UN_KM));

        auditoria.auditar(mensaje);

        ArgumentCaptor<NuevaInfraccion> infraccion = ArgumentCaptor.forClass(
            NuevaInfraccion.class
        );
        verify(auditoria.infraccionServicio).registrar(infraccion.capture());
        assertEquals(
            TipoInfraccion.DESVIO_DE_RUTA,
            infraccion.getValue().tipo()
        );
        assertEquals(
            guia.getEmpresa().getId(),
            infraccion.getValue().empresaId()
        );
        assertEquals(vehiculo.getId(), infraccion.getValue().vehiculoId());
        assertEquals(
            "DESVIO_DE_RUTA:" + guia.getId(),
            infraccion.getValue().claveHecho()
        );
    }

    @Test
    void usaLaToleranciaDeLaConfiguracion() {
        configuracion.setToleranciaDesvioRuta(new BigDecimal("2000"));
        when(
            auditoria.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of(EN_RUTA, A_UN_KM));

        auditoria.auditar(mensaje);

        verify(auditoria.infraccionServicio, never()).registrar(any());
    }

    @Test
    void sinPosicionesNoRegistraInfraccion() {
        when(
            auditoria.trackingRepositorio.posiciones("SAB1234", INICIO, FIN)
        ).thenReturn(List.of());

        auditoria.auditar(mensaje);

        verify(auditoria.infraccionServicio, never()).registrar(any());
    }

    @Test
    void noAuditaUnMensajeObsoleto() {
        ViajeFinalizado obsoleto = new ViajeFinalizado(
            guia.getId(),
            conId(new EventoFin()).getId()
        );
        when(auditoria.viajes.cargar(obsoleto)).thenReturn(Optional.empty());

        auditoria.auditar(obsoleto);

        verifyNoInteractions(
            auditoria.rutaRepositorio,
            auditoria.trackingRepositorio,
            auditoria.configuracionRepositorio,
            auditoria.infraccionServicio
        );
    }

    @Test
    void noAuditaUnaGuiaSinRutaGuardada() {
        when(auditoria.rutaRepositorio.findById(guia.getId())).thenReturn(
            Optional.empty()
        );

        auditoria.auditar(mensaje);

        verifyNoInteractions(
            auditoria.trackingRepositorio,
            auditoria.infraccionServicio
        );
    }

    @Test
    void sinConfiguracionFallaParaReintentar() {
        when(auditoria.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> auditoria.auditar(mensaje)
        );

        assertEquals(CodigoError.CONFIGURACION_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(
            auditoria.trackingRepositorio,
            auditoria.infraccionServicio
        );
    }

    @Test
    void unMensajeInvalidoSePropagaSinAuditar() {
        when(auditoria.viajes.cargar(mensaje)).thenThrow(
            new MensajeInvalidoException("la guia no existe")
        );

        assertThrows(MensajeInvalidoException.class, () ->
            auditoria.auditar(mensaje)
        );

        verifyNoInteractions(auditoria.infraccionServicio);
    }
}
