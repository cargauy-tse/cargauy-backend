package uy.carga.tse.logica.autenticacion.gubuy;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.autenticacion.gubuy.PersonasPdi.DatosPersona;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.testsupport.MutableClock;

/** Prueba el cliente contra un servidor HTTP real local que hace de nodo PDI. */
class PersonasPdiSoapTest {

    private static final String NS = "http://pdi.carga.uy/dnic/sbi/v1";

    private HttpServer server;
    private String url;
    private final AtomicInteger pedidos = new AtomicInteger();
    private final AtomicReference<String> soapAction = new AtomicReference<>();
    private final AtomicReference<String> cuerpo = new AtomicReference<>();
    private volatile int estado = 200;
    private volatile String respuesta = persona(
        "Juan",
        "Carlos",
        "Perez",
        "Gomez",
        "1990-05-17"
    );
    private volatile long demoraMs = 0;
    private final MutableClock reloj = new MutableClock(
        Instant.parse("2026-10-08T12:00:00Z")
    );

    @BeforeEach
    void iniciar() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        url =
            "http://127.0.0.1:" +
            server.getAddress().getPort() +
            "/ServicioBasicoInformacion";
        server.createContext("/ServicioBasicoInformacion", ex -> {
            pedidos.incrementAndGet();
            soapAction.set(ex.getRequestHeaders().getFirst("SOAPAction"));
            cuerpo.set(
                new String(
                    ex.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
                )
            );
            if (demoraMs > 0) {
                try {
                    Thread.sleep(demoraMs);
                } catch (InterruptedException ignored) {}
            }
            byte[] b = respuesta.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add(
                "Content-Type",
                "text/xml; charset=utf-8"
            );
            try {
                ex.sendResponseHeaders(estado, b.length);
                ex.getResponseBody().write(b);
            } catch (IOException ignored) {} // el cliente corto por timeout
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void parar() {
        server.stop(0);
    }

    private PersonasPdiSoap cliente(
        int intentos,
        int fallasBreaker,
        long requestMs
    ) {
        PdiConfig c = new PdiConfig(
            url,
            Duration.ofSeconds(1),
            Duration.ofMillis(requestMs),
            intentos,
            fallasBreaker,
            Duration.ofSeconds(30)
        );
        return new PersonasPdiSoap(c, ci -> Optional.empty(), reloj, ms -> {});
    }

    private PersonasPdiSoap cliente() {
        return cliente(1, 5, 2000);
    }

    private static String persona(
        String n1,
        String n2,
        String a1,
        String a2,
        String fecha
    ) {
        return (
            "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>" +
            "<ObtenerPersonaResponse xmlns=\"" +
            NS +
            "\"><Persona>" +
            "<NroDocumento>12345678</NroDocumento><PrimerNombre>" +
            n1 +
            "</PrimerNombre>" +
            (n2 == null ? "" : "<SegundoNombre>" + n2 + "</SegundoNombre>") +
            "<PrimerApellido>" +
            a1 +
            "</PrimerApellido>" +
            (a2 == null
                ? ""
                : "<SegundoApellido>" + a2 + "</SegundoApellido>") +
            "<FechaNacimiento>" +
            fecha +
            "</FechaNacimiento><Sexo>M</Sexo>" +
            "</Persona></ObtenerPersonaResponse></soap:Body></soap:Envelope>"
        );
    }

    private static String fault(String origen, String codigo) {
        return (
            "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>" +
            "<soap:Fault><faultcode>soap:" +
            origen +
            "</faultcode><faultstring>x</faultstring>" +
            "<detail>" +
            (codigo == null
                ? ""
                : "<ErrorServicio xmlns=\"" +
                  NS +
                  "\"><Codigo>" +
                  codigo +
                  "</Codigo><Mensaje>m</Mensaje></ErrorServicio>") +
            "</detail></soap:Fault></soap:Body></soap:Envelope>"
        );
    }

    @Test
    void devuelveLosDatosConNombresCompuestos() {
        Optional<DatosPersona> r = cliente().obtener("1.234.567-8");
        assertTrue(r.isPresent());
        assertEquals("Juan Carlos", r.get().nombre());
        assertEquals("Perez Gomez", r.get().apellido());
        assertEquals(LocalDate.of(1990, 5, 17), r.get().fechaNacimiento());
    }

    @Test
    void enviaSoapActionYCedulaNormalizada() {
        cliente().obtener("1.234.567-8");
        assertEquals("\"" + NS + "/ObtenerPersona\"", soapAction.get());
        assertTrue(
            cuerpo.get().contains("<NroDocumento>12345678</NroDocumento>")
        );
        assertTrue(cuerpo.get().contains("xmlns=\"" + NS + "\""));
    }

    @Test
    void aceptaNombresSimplesYFechaConZona() {
        respuesta = persona("Ana", null, "Lopez", null, "2000-01-02Z");
        DatosPersona p = cliente().obtener("1").orElseThrow();
        assertEquals("Ana", p.nombre());
        assertEquals("Lopez", p.apellido());
        assertEquals(LocalDate.of(2000, 1, 2), p.fechaNacimiento());
    }

    @Test
    void personaNoEncontradaEsVacioYNoAbreElBreaker() {
        estado = 500;
        respuesta = fault("Client", "PERSONA_NO_ENCONTRADA");
        PersonasPdiSoap c = cliente(1, 2, 2000);
        for (int i = 0; i < 5; i++) {
            assertTrue(c.obtener("1").isEmpty());
        }
        assertEquals(5, pedidos.get());
    }

    @Test
    void documentoInvalidoEsVacio() {
        estado = 500;
        respuesta = fault("Client", "DOCUMENTO_INVALIDO");
        assertTrue(cliente().obtener("1").isEmpty());
    }

    @Test
    void faultDeServidorEsNoDisponible() {
        estado = 500;
        respuesta = fault("Server", null);
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente().obtener("1")
        );
        assertEquals(CodigoError.PDI_NO_DISPONIBLE, e.codigo());
    }

    @Test
    void faultDeClienteDesconocidoEsNoDisponible() {
        estado = 500;
        respuesta = fault("Client", "OTRO");
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().obtener("1")
        );
    }

    @Test
    void htmlConEstado503EsNoDisponible() {
        estado = 503;
        respuesta = "<html><body>Service Unavailable</body></html>";
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().obtener("1")
        );
    }

    @Test
    void xmlMalFormadoEsNoDisponible() {
        respuesta = "<soap:Envelope><no cierra";
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().obtener("1")
        );
    }

    @Test
    void rechazaDoctype() {
        respuesta =
            "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e \"boom\">]>" +
            persona("A", null, "B", null, "1990-01-01");
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().obtener("1")
        );
    }

    @Test
    void respuestaSinFechaValidaEsNoDisponible() {
        respuesta = persona("A", null, "B", null, "ayer");
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente().obtener("1")
        );
    }

    @Test
    void timeoutEsNoDisponible() {
        demoraMs = 1500;
        long t0 = System.nanoTime();
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente(1, 5, 300).obtener("1")
        );
        assertTrue(Duration.ofNanos(System.nanoTime() - t0).toMillis() < 1400);
    }

    @Test
    void reintentaAnteFallaTransitoria() {
        estado = 503;
        respuesta = "oops";
        server.removeContext("/ServicioBasicoInformacion");
        AtomicInteger n = new AtomicInteger();
        server.createContext("/ServicioBasicoInformacion", ex -> {
            ex.getRequestBody().readAllBytes();
            boolean ok = n.incrementAndGet() >= 2;
            byte[] b = (
                ok ? persona("Ana", null, "Lopez", null, "2000-01-02") : "oops"
            ).getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 503, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        assertTrue(cliente(2, 5, 2000).obtener("1").isPresent());
        assertEquals(2, n.get());
    }

    @Test
    void sinRespuestaAgotaLosIntentos() {
        estado = 503;
        respuesta = "oops";
        assertThrows(ServicioNoDisponibleException.class, () ->
            cliente(3, 10, 2000).obtener("1")
        );
        assertEquals(3, pedidos.get());
    }

    @Test
    void elBreakerSeAbreFallaRapidoYSeRecupera() {
        estado = 503;
        respuesta = "oops";
        PersonasPdiSoap c = cliente(1, 2, 2000);
        assertThrows(ServicioNoDisponibleException.class, () -> c.obtener("1"));
        assertThrows(ServicioNoDisponibleException.class, () -> c.obtener("1"));
        int antes = pedidos.get();
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> c.obtener("1")
        );
        assertEquals(antes, pedidos.get(), "abierto no debe pegarle a la PDI");
        assertEquals(CodigoError.PDI_NO_DISPONIBLE, e.codigo());
        assertTrue(e.getMessage().contains("PDI"));

        estado = 200;
        respuesta = persona("Ana", null, "Lopez", null, "2000-01-02");
        reloj.advance(Duration.ofSeconds(31));
        assertTrue(c.obtener("1").isPresent());
        assertTrue(c.obtener("1").isPresent());
    }

    @Test
    void conBreakerAbiertoNoReintenta() {
        estado = 503;
        respuesta = "oops";
        PersonasPdiSoap c = cliente(5, 1, 2000);
        assertThrows(ServicioNoDisponibleException.class, () -> c.obtener("1"));
        assertEquals(1, pedidos.get());
    }

    @Test
    void sinUrlDelegaEnLaSimulada() {
        PdiConfig sin = new PdiConfig(
            null,
            Duration.ofSeconds(1),
            Duration.ofSeconds(1),
            1,
            5,
            Duration.ofSeconds(30)
        );
        DatosPersona d = new DatosPersona(
            "Sim",
            "Ulada",
            LocalDate.of(1980, 1, 1)
        );
        PersonasPdiSoap c = new PersonasPdiSoap(
            sin,
            ci -> Optional.of(d),
            reloj,
            ms -> {}
        );
        assertEquals(d, c.obtener("1").orElseThrow());
        assertEquals(0, pedidos.get());
    }
}
