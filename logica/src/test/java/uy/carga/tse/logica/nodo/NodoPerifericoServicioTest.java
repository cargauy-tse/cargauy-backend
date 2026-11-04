package uy.carga.tse.logica.nodo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.nodo.ConfiguracionNodosDto;
import uy.carga.tse.datatypes.nodo.CrearNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.DetalleNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.ModificarNodoPerifericoDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.tracking.ActividadProveedor;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;

class NodoPerifericoServicioTest {

    private static final Instant AHORA = Instant.parse("2026-11-01T12:00:00Z");
    private static final String URL = "http://localhost:3100";

    private final NodoPerifericoServicio servicio =
        new NodoPerifericoServicio();

    @BeforeEach
    void preparar() {
        servicio.nodoRepositorio = mock(NodoPerifericoRepositorio.class);
        servicio.nodoMapper = new NodoPerifericoMapperImpl();
        servicio.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        servicio.clienteNodos = mock(ClienteNodoPeriferico.class);
        servicio.eventosTracking = mock(EventosTrackingRepositorio.class);
        servicio.reloj = new MutableClock(AHORA);
        when(servicio.nodoRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.nodoRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
        when(servicio.nodoRepositorio.buscar(any(), anyString())).thenReturn(
            Optional.empty()
        );
    }

    private NodoPeriferico nodo(TipoNodoPeriferico tipo, String nombre) {
        NodoPeriferico nodo = conId(new NodoPeriferico());
        nodo.setTipo(tipo);
        nodo.setNombre(nombre);
        nodo.setUrlApi(URL);
        when(servicio.nodoRepositorio.findById(nodo.getId())).thenReturn(
            Optional.of(nodo)
        );
        return nodo;
    }

    @Test
    void creaUnNodoDeTrackingConLaUrlNormalizadaYEstadoDesconocido() {
        DetalleNodoPerifericoDto creado = servicio.crear(
            new CrearNodoPerifericoDto(
                "tracking",
                " tracking-sur ",
                " http://localhost:3100/ "
            )
        );

        assertEquals("TRACKING", creado.tipo());
        assertEquals("tracking-sur", creado.nombre());
        assertEquals(URL, creado.urlApi());
        assertEquals("DESCONOCIDO", creado.estado());
    }

    @Test
    void noCreaDosNodosDelMismoTipoConElMismoNombre() {
        NodoPeriferico existente = nodo(TipoNodoPeriferico.TRACKING, "sur");
        when(
            servicio.nodoRepositorio.buscar(TipoNodoPeriferico.TRACKING, "sur")
        ).thenReturn(Optional.of(existente));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crear(new CrearNodoPerifericoDto("TRACKING", "sur", URL))
        );

        assertEquals(CodigoError.NODO_PERIFERICO_DUPLICADO, e.codigo());
        verify(servicio.nodoRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnTipoDesconocido() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.crear(
                    new CrearNodoPerifericoDto("SATELITE", "sur", URL)
                )
        );

        assertEquals(CodigoError.TIPO_NODO_INVALIDO, e.codigo());
    }

    @Test
    void rechazaUrlsQueNoSonHttp() {
        for (String url : new String[] {
            "ftp://nodo",
            "localhost:3100",
            "http://",
            "http://nodo/?a=1",
        }) {
            ValidacionNegocioException e = assertThrows(
                ValidacionNegocioException.class,
                () -> NodoPerifericoServicio.normalizarUrl(url),
                url
            );
            assertEquals(CodigoError.URL_NODO_INVALIDA, e.codigo());
        }
    }

    @Test
    void modificarPuedeDejarElMismoNombre() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        when(
            servicio.nodoRepositorio.buscar(TipoNodoPeriferico.TRACKING, "sur")
        ).thenReturn(Optional.of(nodo));

        DetalleNodoPerifericoDto modificado = servicio.modificar(
            nodo.getId(),
            new ModificarNodoPerifericoDto("sur", "https://sur.example.com")
        );

        assertEquals("https://sur.example.com", modificado.urlApi());
    }

    @Test
    void encenderGuardaElEstadoQueInformaElNodo() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        nodo.setUltimoError("error viejo");
        when(servicio.clienteNodos.encender(URL)).thenReturn(
            new RespuestaNodoPeriferico("sur", EstadoNodoPeriferico.ENCENDIDO)
        );

        DetalleNodoPerifericoDto resultado = servicio.encender(nodo.getId());

        assertEquals("ENCENDIDO", resultado.estado());
        assertEquals(AHORA, resultado.ultimoChequeo());
        assertNull(resultado.ultimoError());
        verify(servicio.nodoRepositorio).update(nodo);
    }

    @Test
    void unNodoQueNoRespondeQuedaSinRespuestaYSeLanzaLaExcepcion() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        nodo.setEstado(EstadoNodoPeriferico.ENCENDIDO);
        when(servicio.clienteNodos.apagar(URL)).thenThrow(
            new ServicioNoDisponibleException(
                CodigoError.NODO_PERIFERICO_SIN_RESPUESTA,
                "Nodo de tracking: HTTP 500"
            )
        );

        assertThrows(ServicioNoDisponibleException.class, () ->
            servicio.apagar(nodo.getId())
        );

        assertEquals(EstadoNodoPeriferico.SIN_RESPUESTA, nodo.getEstado());
        assertEquals("Nodo de tracking: HTTP 500", nodo.getUltimoError());
        assertEquals(AHORA, nodo.getUltimoChequeo());
        verify(servicio.nodoRepositorio).update(nodo);
    }

    @Test
    void avisaSiElNodoInformaOtroNombre() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        when(servicio.clienteNodos.estado(URL)).thenReturn(
            new RespuestaNodoPeriferico("norte", EstadoNodoPeriferico.APAGADO)
        );

        DetalleNodoPerifericoDto resultado = servicio.verificar(nodo.getId());

        assertEquals("APAGADO", resultado.estado());
        assertTrue(resultado.ultimoError().contains("'norte'"));
    }

    @Test
    void losNodosDeBalanzasTambienSeControlan() {
        NodoPeriferico balanzas = nodo(TipoNodoPeriferico.BALANZAS, "este");
        when(servicio.clienteNodos.apagar(URL)).thenReturn(
            new RespuestaNodoPeriferico("este", EstadoNodoPeriferico.APAGADO)
        );

        DetalleNodoPerifericoDto resultado = servicio.apagar(balanzas.getId());

        assertEquals("APAGADO", resultado.estado());
        assertNull(resultado.ultimoError());
        // Los de balanzas no tienen actividad de tracking
        assertNull(resultado.eventosUltimaHora());
        verifyNoInteractions(servicio.eventosTracking);
    }

    @Test
    void enLosNodosDeBalanzasNoSeComparaElNombre() {
        NodoPeriferico balanzas = nodo(TipoNodoPeriferico.BALANZAS, "este");
        when(servicio.clienteNodos.estado(URL)).thenReturn(
            new RespuestaNodoPeriferico(
                "balanzas",
                EstadoNodoPeriferico.ENCENDIDO
            )
        );

        DetalleNodoPerifericoDto resultado = servicio.verificar(
            balanzas.getId()
        );

        assertEquals("ENCENDIDO", resultado.estado());
        assertNull(resultado.ultimoError());
    }

    @Test
    void unNodoInexistenteEsNoEncontrado() {
        UUID id = UUID.randomUUID();
        when(servicio.nodoRepositorio.findById(id)).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.verificar(id)
        );

        assertEquals(CodigoError.NODO_PERIFERICO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void elDetalleDeUnNodoDeTrackingTraeSuActividad() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        Instant ultimo = AHORA.minusSeconds(20);
        when(
            servicio.eventosTracking.actividad(
                "sur",
                AHORA.minus(Duration.ofHours(1))
            )
        ).thenReturn(new ActividadProveedor(ultimo, 120));

        DetalleNodoPerifericoDto detalle = servicio.obtener(nodo.getId());

        assertEquals(ultimo, detalle.ultimaActividad());
        assertEquals(120L, detalle.eventosUltimaHora());
    }

    @Test
    void siMongoFallaElDetalleSaleSinActividad() {
        NodoPeriferico nodo = nodo(TipoNodoPeriferico.TRACKING, "sur");
        when(servicio.eventosTracking.actividad(anyString(), any())).thenThrow(
            new IllegalStateException("mongo caido")
        );

        DetalleNodoPerifericoDto detalle = servicio.obtener(nodo.getId());

        assertNull(detalle.ultimaActividad());
        assertNull(detalle.eventosUltimaHora());
    }

    @Test
    void cambiaElIntervaloDeChequeo() {
        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setIntervaloChequeoNodos(Duration.ofSeconds(60));
        when(servicio.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );

        servicio.modificarConfiguracion(new ConfiguracionNodosDto(30L));

        assertEquals(
            Duration.ofSeconds(30),
            configuracion.getIntervaloChequeoNodos()
        );
        assertEquals(
            30L,
            servicio.obtenerConfiguracion().intervaloChequeoSegundos()
        );
        verify(servicio.configuracionRepositorio).update(configuracion);
    }
}
