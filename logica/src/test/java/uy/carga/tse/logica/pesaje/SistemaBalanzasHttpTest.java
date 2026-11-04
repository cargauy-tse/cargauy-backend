package uy.carga.tse.logica.pesaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.nodo.NodoPerifericoRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

/**
 * Prueba el cliente contra servidores HTTP reales locales que hacen de nodos
 * de balanzas.
 */
class SistemaBalanzasHttpTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 10, 14);
    private static final LocalDate HASTA = LocalDate.of(2026, 10, 16);

    private final MutableClock reloj = new MutableClock(
        Instant.parse("2026-10-16T15:00:00Z")
    );

    // Nodos registrados (lo que devuelve el repositorio en cada consulta)
    private final List<NodoPeriferico> registrados =
        new CopyOnWriteArrayList<>();
    private final List<NodoFalso> levantados = new ArrayList<>();

    // El nodo de la mayoria de las pruebas
    private NodoFalso nodo;
    private List<String> consultas;

    private record Respuesta(int estado, String cuerpo, long demoraMs) {}

    /** Un nodo de balanzas: un servidor local con respuestas en cola. */
    private final class NodoFalso {

        final HttpServer server;
        final NodoPeriferico registro;
        final List<String> consultas = new CopyOnWriteArrayList<>();
        final List<String> tokens = new CopyOnWriteArrayList<>();
        // Respuestas en orden; la ultima se repite
        final Deque<Respuesta> respuestas = new ArrayDeque<>();

        NodoFalso(String nombre) throws IOException {
            server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
            );
            server.setExecutor(Executors.newCachedThreadPool());
            server.createContext("/pesajes", ex -> {
                consultas.add(ex.getRequestURI().getRawQuery());
                tokens.add(
                    String.valueOf(
                        ex.getRequestHeaders().getFirst("x-admin-token")
                    )
                );
                Respuesta r;
                synchronized (respuestas) {
                    r =
                        respuestas.size() > 1
                            ? respuestas.poll()
                            : respuestas.peek();
                }
                if (r.demoraMs() > 0) {
                    try {
                        Thread.sleep(r.demoraMs());
                    } catch (InterruptedException ignored) {}
                }
                byte[] b = r.cuerpo().getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                try {
                    ex.sendResponseHeaders(r.estado(), b.length);
                    ex.getResponseBody().write(b);
                } catch (IOException ignored) {} // el cliente corto por timeout
                ex.close();
            });
            server.start();
            registro = conId(new NodoPeriferico());
            registro.setTipo(TipoNodoPeriferico.BALANZAS);
            registro.setNombre(nombre);
            registro.setUrlApi(
                "http://127.0.0.1:" + server.getAddress().getPort()
            );
            registrados.add(registro);
            levantados.add(this);
        }

        void responder(int estado, String cuerpo) {
            respuestas.add(new Respuesta(estado, cuerpo, 0));
        }
    }

    @BeforeEach
    void iniciar() throws IOException {
        nodo = new NodoFalso("este");
        consultas = nodo.consultas;
    }

    @AfterEach
    void parar() {
        levantados.forEach(n -> n.server.stop(0));
    }

    private void responder(int estado, String cuerpo) {
        nodo.responder(estado, cuerpo);
    }

    private SistemaBalanzasHttp cliente(String... variables) {
        Map<String, String> entorno = new HashMap<>();
        entorno.put("BALANZAS_INTENTOS", "1");
        for (int i = 0; i < variables.length; i += 2) {
            entorno.put(variables[i], variables[i + 1]);
        }
        SistemaBalanzasHttp cliente = new SistemaBalanzasHttp();
        cliente.reloj = reloj;
        cliente.pausa = ms -> {};
        cliente.nodoRepositorio = mock(NodoPerifericoRepositorio.class);
        when(
            cliente.nodoRepositorio.todosDeTipo(TipoNodoPeriferico.BALANZAS)
        ).thenAnswer(inv ->
            registrados
                .stream()
                .sorted(Comparator.comparing(NodoPeriferico::getNombre))
                // Como la consulta real: por nombre
                .toList()
        );
        cliente.iniciar(entorno::get);
        return cliente;
    }

    private static String pagina(int totalPaginas, String... pesajes) {
        return (
            "{\"data\":[" +
            String.join(",", pesajes) +
            "],\"page\":1,\"pageSize\":100,\"total\":" +
            pesajes.length +
            ",\"totalPages\":" +
            totalPaginas +
            "}"
        );
    }

    private static String pesaje(String matricula, String instante, int peso) {
        return (
            "{" +
            (matricula == null ? "" : "\"matricula\":\"" + matricula + "\",") +
            "\"timestamp\":\"" +
            instante +
            "\",\"peso\":" +
            peso +
            "}"
        );
    }

    @Test
    void devuelveLosPesajesDeTodasLasPaginas() {
        responder(
            200,
            pagina(2, pesaje("SAB1234", "2026-10-15T14:00:00Z", 31500))
        );
        responder(
            200,
            pagina(2, pesaje("SBA9999", "2026-10-15T18:00:00Z", 40250))
        );

        List<Pesaje> pesajes = cliente().pesajesDelNodo(
            nodo.registro,
            DESDE,
            HASTA
        );

        assertEquals(
            List.of(
                new Pesaje(
                    "SAB1234",
                    Instant.parse("2026-10-15T14:00:00Z"),
                    new BigDecimal("31500"),
                    "este"
                ),
                new Pesaje(
                    "SBA9999",
                    Instant.parse("2026-10-15T18:00:00Z"),
                    new BigDecimal("40250"),
                    "este"
                )
            ),
            pesajes
        );
        assertEquals(2, consultas.size());
        assertEquals(
            "fechaInicio=2026-10-14&fechaFin=2026-10-16&page=1&pageSize=100",
            consultas.get(0)
        );
        assertTrue(consultas.get(1).contains("page=2"));
    }

    @Test
    void sinPesajesHaceUnaSolaConsulta() {
        responder(200, pagina(0));
        assertEquals(
            List.of(),
            cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
        assertEquals(1, consultas.size());
    }

    @Test
    void consultaPorMatriculaYLaUsaSiElPesajeNoLaTrae() {
        responder(200, pagina(1, pesaje(null, "2026-10-15T14:00:00Z", 31500)));

        List<Pesaje> pesajes = cliente()
            .pesajesDe(" SAB 12 ", DESDE, HASTA)
            .pesajes();

        assertEquals("SAB 12", pesajes.get(0).matricula());
        assertTrue(consultas.get(0).endsWith("&matricula=SAB+12"));
    }

    @Test
    void reintentaAnteUnErrorDelServidor() {
        responder(500, "{\"error\":\"Error interno\"}");
        responder(200, pagina(1, pesaje("SAB1234", "2026-10-15T14:00:00Z", 1)));

        List<Pesaje> pesajes = cliente("BALANZAS_INTENTOS", "3").pesajesDelNodo(
            nodo.registro,
            DESDE,
            HASTA
        );

        assertEquals(1, pesajes.size());
        assertEquals(2, consultas.size());
    }

    @Test
    void fallaConBalanzasNoDisponibleSiAgotaLosIntentos() {
        responder(503, "");
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () ->
                cliente("BALANZAS_INTENTOS", "2").pesajesDelNodo(
                    nodo.registro,
                    DESDE,
                    HASTA
                )
        );
        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
        assertEquals(2, consultas.size());
    }

    @Test
    void fallaSiNoRespondeATiempo() {
        nodo.respuestas.add(new Respuesta(200, pagina(0), 2000));
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () ->
                cliente("BALANZAS_REQUEST_TIMEOUT_MS", "200").pesajesDelNodo(
                    nodo.registro,
                    DESDE,
                    HASTA
                )
        );
        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
    }

    @Test
    void fallaSiLaRespuestaEsIlegible() {
        responder(
            200,
            "{\"data\":[{\"matricula\":\"SAB1234\"}],\"totalPages\":1}"
        );
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
    }

    @Test
    void siFallaUnaPaginaFallaLaConsultaEntera() {
        responder(200, pagina(2, pesaje("SAB1234", "2026-10-15T14:00:00Z", 1)));
        responder(500, "");
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
    }

    @Test
    void conElBreakerAbiertoFallaSinConsultar() {
        responder(500, "");
        SistemaBalanzasHttp cliente = cliente("BALANZAS_BREAKER_FALLAS", "2");
        for (int i = 0; i < 2; i++) {
            assertThrows(ServicioNoDisponibleException.class, () ->
                cliente.pesajesDelNodo(nodo.registro, DESDE, HASTA)
            );
        }
        int hechas = consultas.size();

        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente.pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
        assertEquals(hechas, consultas.size());

        // Pasado el tiempo abierto prueba de nuevo y, si responde, se cierra
        reloj.advance(Duration.ofSeconds(61));
        nodo.respuestas.clear();
        responder(200, pagina(0));
        assertEquals(
            List.of(),
            cliente.pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
        assertEquals(hechas + 1, consultas.size());
    }

    @Test
    void sinNodosRegistradosFallaConBalanzasNoDisponible() {
        registrados.clear();
        SistemaBalanzasHttp cliente = cliente();

        assertFalse(cliente.configurado());
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente.pesajesDe("SAB1234", DESDE, HASTA)
        );
        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
        assertEquals(0, consultas.size());
    }

    @Test
    void conUnNodoRegistradoEstaConfigurado() {
        assertTrue(cliente().configurado());
    }

    @Test
    void juntaLosPesajesDeTodosLosNodosOrdenadosYMarcadosConSuBalanza()
        throws IOException {
        NodoFalso oeste = new NodoFalso("oeste");
        responder(
            200,
            pagina(
                1,
                pesaje("SAB1234", "2026-10-15T14:00:00Z", 31500),
                pesaje("SAB1234", "2026-10-15T20:00:00Z", 30000)
            )
        );
        oeste.responder(
            200,
            pagina(1, pesaje("SAB1234", "2026-10-15T17:00:00Z", 31000))
        );

        List<Pesaje> pesajes = cliente()
            .pesajesDe("SAB1234", DESDE, HASTA)
            .pesajes();

        assertEquals(
            List.of("este", "oeste", "este"),
            pesajes.stream().map(Pesaje::balanza).toList()
        );
        assertEquals(
            List.of(
                Instant.parse("2026-10-15T14:00:00Z"),
                Instant.parse("2026-10-15T17:00:00Z"),
                Instant.parse("2026-10-15T20:00:00Z")
            ),
            pesajes.stream().map(Pesaje::timestamp).toList()
        );
        assertEquals(1, consultas.size());
        assertEquals(1, oeste.consultas.size());
    }

    @Test
    void unPesajeQueInformanDosNodosSeCuentaUnaVez() throws IOException {
        NodoFalso copia = new NodoFalso("copia");
        String mismo = pesaje("SAB1234", "2026-10-15T14:00:00Z", 31500);
        responder(200, pagina(1, mismo));
        copia.responder(
            200,
            pagina(1, mismo, pesaje("SAB1234", "2026-10-15T14:00:00Z", 29000))
        );

        List<Pesaje> pesajes = cliente()
            .pesajesDe("SAB1234", DESDE, HASTA)
            .pesajes();

        assertEquals(2, pesajes.size());
    }

    @Test
    void siUnNodoFallaSeConsultaAlRestoYSeInformaCual() throws IOException {
        NodoFalso oeste = new NodoFalso("oeste");
        responder(200, pagina(1, pesaje("SAB1234", "2026-10-15T14:00:00Z", 1)));
        oeste.responder(
            503,
            "{\"error\":\"El nodo de balanzas est\u00e1 apagado\"}"
        );

        ConsultaPesajes consulta = cliente().pesajesDe("SAB1234", DESDE, HASTA);

        assertEquals(1, consulta.pesajes().size());
        assertEquals("este", consulta.pesajes().get(0).balanza());
        assertEquals(List.of("oeste"), consulta.nodosSinRespuesta());
        assertFalse(consulta.completa());
    }

    @Test
    void siNoRespondeNingunNodoFallaYLosNombra() throws IOException {
        NodoFalso oeste = new NodoFalso("oeste");
        responder(500, "");
        oeste.responder(503, "");

        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().pesajesDe("SAB1234", DESDE, HASTA)
        );

        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
        assertTrue(e.getMessage().contains("este, oeste"), e.getMessage());
    }

    @Test
    void elErrorDeUnNodoDiceCualYPorQue() {
        responder(503, "");

        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );

        assertTrue(e.getMessage().contains("este"), e.getMessage());
        assertTrue(e.getMessage().contains("503"), e.getMessage());
    }

    @Test
    void cadaNodoTieneSuPropioBreaker() throws IOException {
        NodoFalso roto = new NodoFalso("a-roto");
        roto.responder(500, "");
        responder(200, pagina(0));
        SistemaBalanzasHttp cliente = cliente("BALANZAS_BREAKER_FALLAS", "1");

        // Se abre el breaker del roto; el otro se sigue consultando
        for (int i = 0; i < 3; i++) {
            ConsultaPesajes consulta = cliente.pesajesDe(
                "SAB1234",
                DESDE,
                HASTA
            );
            assertEquals(List.of("a-roto"), consulta.nodosSinRespuesta());
        }

        assertEquals(1, roto.consultas.size(), "con el breaker abierto");
        assertEquals(3, consultas.size());
    }

    @Test
    void mandaElTokenDeLosNodosPerifericos() {
        responder(200, pagina(0));

        cliente("NODOS_PERIFERICOS_TOKEN", "secreto").pesajesDelNodo(
            nodo.registro,
            DESDE,
            HASTA
        );

        assertEquals(List.of("secreto"), nodo.tokens);
    }

    @Test
    void sinTokenNoMandaElHeader() {
        responder(200, pagina(0));

        cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA);

        assertEquals(List.of("null"), nodo.tokens);
    }

    @Test
    void unTokenRechazadoLoDiceEnElMensaje() {
        responder(401, "{}");

        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );

        assertTrue(
            e.getMessage().contains("NODOS_PERIFERICOS_TOKEN"),
            e.getMessage()
        );
    }

    @Test
    void rechazaUnaMatriculaVaciaSinConsultar() {
        SistemaBalanzasHttp cliente = cliente();

        for (String matricula : new String[] { null, "  " }) {
            ValidacionNegocioException e = assertThrows(
                ValidacionNegocioException.class,
                () -> cliente.pesajesDe(matricula, DESDE, HASTA).pesajes()
            );
            assertEquals(CodigoError.DATOS_INVALIDOS, e.codigo());
        }
        assertEquals(0, consultas.size());
    }

    @Test
    void rechazaUnRangoQueTerminaAntesDeEmpezar() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> cliente().pesajesDelNodo(nodo.registro, HASTA, DESDE)
        );
        assertEquals(CodigoError.DATOS_INVALIDOS, e.codigo());
        assertEquals(0, consultas.size());
    }

    @Test
    void unRangoDeUnSoloDiaEsValido() {
        responder(200, pagina(0));

        assertEquals(
            List.of(),
            cliente().pesajesDelNodo(nodo.registro, DESDE, DESDE)
        );
        assertTrue(
            consultas
                .get(0)
                .startsWith("fechaInicio=2026-10-14&fechaFin=2026-10-14")
        );
    }

    @Test
    void siElBreakerSeAbreNoSigueReintentando() {
        responder(500, "");

        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente(
                "BALANZAS_INTENTOS",
                "3",
                "BALANZAS_BREAKER_FALLAS",
                "1"
            ).pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );

        assertEquals(
            1,
            consultas.size(),
            "con el breaker abierto no reintenta"
        );
    }

    @Test
    void conMatriculaEnBlancoEnElPesajeUsaLaConsultada() {
        responder(200, pagina(1, pesaje("  ", "2026-10-15T14:00:00Z", 100)));

        List<Pesaje> pesajes = cliente()
            .pesajesDe("SAB1234", DESDE, HASTA)
            .pesajes();

        assertEquals("SAB1234", pesajes.get(0).matricula());
    }

    @Test
    void unPesajeSinMatriculaEnUnaConsultaGeneralEsIlegible() {
        responder(200, pagina(1, pesaje(null, "2026-10-15T14:00:00Z", 100)));

        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );
        assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
        assertTrue(e.getMessage().contains("ilegible"));
    }

    @Test
    void laMatriculaDelPesajeSeRecortaYTienePrioridad() {
        responder(
            200,
            pagina(1, pesaje(" XYZ9876 ", "2026-10-15T14:00:00Z", 31500))
        );

        Pesaje pesaje = cliente()
            .pesajesDe("SAB1234", DESDE, HASTA)
            .pesajes()
            .get(0);

        assertEquals("XYZ9876", pesaje.matricula());
        assertEquals(new BigDecimal("31500"), pesaje.peso());
        assertEquals(Instant.parse("2026-10-15T14:00:00Z"), pesaje.timestamp());
    }

    @Test
    void unHiloInterrumpidoFallaYConservaLaInterrupcion() {
        responder(200, pagina(0));
        SistemaBalanzasHttp cliente = cliente("BALANZAS_INTENTOS", "2");
        // la pausa real: interrumpida, vuelve enseguida
        cliente.pausa = new SistemaBalanzasHttp().pausa;
        Thread.currentThread().interrupt();
        try {
            ServicioNoDisponibleException e = assertThrows(
                ServicioNoDisponibleException.class,
                () -> cliente.pesajesDelNodo(nodo.registro, DESDE, HASTA)
            );
            assertEquals(CodigoError.BALANZAS_NO_DISPONIBLE, e.codigo());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void laPausaPorDefectoEsperaEntreIntentos() {
        responder(500, "");
        responder(200, pagina(0));
        SistemaBalanzasHttp cliente = cliente("BALANZAS_INTENTOS", "2");
        cliente.pausa = new SistemaBalanzasHttp().pausa;
        long inicio = System.nanoTime();

        assertEquals(
            List.of(),
            cliente.pesajesDelNodo(nodo.registro, DESDE, HASTA)
        );

        assertTrue(
            Duration.ofNanos(System.nanoTime() - inicio).toMillis() >=
                SistemaBalanzasHttp.PAUSA_ENTRE_INTENTOS_MS
        );
        assertEquals(2, consultas.size());
    }
}
