package uy.carga.tse.logica.pesaje;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.autenticacion.gubuy.CircuitBreaker;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.nodo.NodoPerifericoRepositorio;
import uy.carga.tse.logica.nodo.NodosPerifericosConfig;

/**
 * Cliente REST de los nodos perifericos de balanzas (repo sistema-balanzas):
 * {@code GET /pesajes?fechaInicio&fechaFin[&matricula]&page&pageSize}.
 * <p>
 * Los nodos son los de tipo BALANZAS de la tabla {@code nodos_perifericos}
 * (los registra el administrador en el backoffice); se leen en cada
 * consulta, asi que dar de alta o de baja un nodo aplica sin redesplegar. A
 * cada nodo se le piden todas las paginas y cada pesaje queda marcado con el
 * nombre del nodo que lo informo. En la consulta por matricula se juntan los
 * de todos los nodos que respondan, ordenados por instante; si dos nodos
 * informan el mismo pesaje (misma matricula, instante y peso, p. ej. dos
 * registros apuntando a la misma balanza) se cuenta una sola vez.
 * <p>
 * Resiliencia (AC10): timeouts de conexion y de pedido, reintentos por
 * pagina (la consulta es de solo lectura) y un circuit breaker por nodo, para
 * que uno caido no corte las consultas a los demas mas de lo necesario.
 * Cualquier falla de un nodo (timeout, red, HTTP distinto de 200 -un nodo
 * apagado responde 503-, JSON ilegible) es
 * {@link ServicioNoDisponibleException} con BALANZAS_NO_DISPONIBLE para ese
 * nodo: si falla una de sus paginas no se usa ninguna (no hay datos parciales
 * de un mismo nodo). En la consulta por matricula los demas nodos se
 * consultan igual y los caidos se informan en
 * {@link ConsultaPesajes#nodosSinRespuesta()}; solo falla si no responde
 * ninguno.
 */
@ApplicationScoped
public class SistemaBalanzasHttp implements SistemaBalanzas {

    // Maximo que acepta el nodo
    static final int TAMANIO_PAGINA = 100;
    static final String HEADER_TOKEN = "x-admin-token";
    static final long PAUSA_ENTRE_INTENTOS_MS = 500;

    private static final Logger log = LoggerFactory.getLogger(
        SistemaBalanzasHttp.class
    );

    Clock reloj = Clock.systemUTC();
    LongConsumer pausa = SistemaBalanzasHttp::dormir;

    @Inject
    NodoPerifericoRepositorio nodoRepositorio;

    BalanzasConfig config;
    // Header x-admin-token: el mismo que el de la API de control
    String token;
    HttpClient http;

    // Uno por nodo; la clave incluye la URL para que editarla lo reinicie
    final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        config = BalanzasConfig.fromLookup(entorno);
        token = NodosPerifericosConfig.fromLookup(entorno).token();
        http = HttpClient.newBuilder()
            .connectTimeout(config.connectTimeout())
            .build();
        String urlVieja = entorno.apply("BALANZAS_URL");
        if (urlVieja != null && !urlVieja.isBlank()) {
            log.warn(
                "BALANZAS_URL ya no se usa: los nodos de balanzas se" +
                    " registran en la pagina de nodos perifericos del" +
                    " backoffice ({})",
                urlVieja.strip()
            );
        }
    }

    @Override
    public List<NodoPeriferico> nodos() {
        return nodoRepositorio.todosDeTipo(TipoNodoPeriferico.BALANZAS);
    }

    @Override
    public List<Pesaje> pesajesDelNodo(
        NodoPeriferico nodo,
        LocalDate desde,
        LocalDate hasta
    ) {
        validarRango(desde, hasta);
        return delNodo(nodo, null, desde, hasta);
    }

    @Override
    public ConsultaPesajes pesajesDe(
        String matricula,
        LocalDate desde,
        LocalDate hasta
    ) {
        if (matricula == null || matricula.isBlank()) {
            throw new ValidacionNegocioException(
                CodigoError.DATOS_INVALIDOS,
                "Falta la matricula"
            );
        }
        validarRango(desde, hasta);
        List<NodoPeriferico> nodos = nodos();
        if (nodos.isEmpty()) {
            throw new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "No hay nodos de balanzas registrados"
            );
        }
        List<Pesaje> pesajes = new ArrayList<>();
        List<String> sinRespuesta = new ArrayList<>();
        ServicioNoDisponibleException ultima = null;
        for (NodoPeriferico nodo : nodos) {
            try {
                pesajes.addAll(delNodo(nodo, matricula.strip(), desde, hasta));
            } catch (ServicioNoDisponibleException e) {
                sinRespuesta.add(nodo.getNombre());
                ultima = e;
                log.warn("{}", e.getMessage());
            }
        }
        if (sinRespuesta.size() == nodos.size()) {
            throw new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "No respondio ningun nodo de balanzas (" +
                    String.join(", ", sinRespuesta) +
                    ")",
                ultima
            );
        }
        return new ConsultaPesajes(Pesaje.juntar(pesajes), sinRespuesta);
    }

    private static void validarRango(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde)) {
            throw new ValidacionNegocioException(
                CodigoError.DATOS_INVALIDOS,
                "El rango termina antes de empezar: " + desde + " " + hasta
            );
        }
    }

    private List<Pesaje> delNodo(
        NodoPeriferico nodo,
        String matricula,
        LocalDate desde,
        LocalDate hasta
    ) {
        CircuitBreaker breaker = breakers.computeIfAbsent(
            nodo.getId() + " " + nodo.getUrlApi(),
            clave ->
                new CircuitBreaker(
                    config.breakerFallas(),
                    config.breakerAbierto(),
                    reloj,
                    CodigoError.BALANZAS_NO_DISPONIBLE,
                    "Nodo de balanzas " + nodo.getNombre()
                )
        );
        List<Pesaje> pesajes = new ArrayList<>();
        int pagina = 1;
        int totalPaginas;
        do {
            Pagina resultado = conReintentos(
                nodo,
                breaker,
                matricula,
                desde,
                hasta,
                pagina
            );
            pesajes.addAll(resultado.pesajes());
            totalPaginas = resultado.totalPaginas();
            pagina++;
        } while (pagina <= totalPaginas);
        return pesajes;
    }

    private Pagina conReintentos(
        NodoPeriferico nodo,
        CircuitBreaker breaker,
        String matricula,
        LocalDate desde,
        LocalDate hasta,
        int pagina
    ) {
        ServicioNoDisponibleException ultima = null;
        for (int intento = 1; intento <= config.intentos(); intento++) {
            try {
                return breaker.execute(() ->
                    consultar(nodo, matricula, desde, hasta, pagina)
                );
            } catch (ServicioNoDisponibleException e) {
                ultima = e;
                if (
                    breaker.state() == CircuitBreaker.State.OPEN ||
                    intento == config.intentos()
                ) {
                    break;
                }
                log.warn(
                    "Nodo de balanzas {}: intento {}/{} fallido ({})",
                    nodo.getNombre(),
                    intento,
                    config.intentos(),
                    e.getMessage()
                );
                pausa.accept(PAUSA_ENTRE_INTENTOS_MS);
            }
        }
        throw ultima;
    }

    private Pagina consultar(
        NodoPeriferico nodo,
        String matricula,
        LocalDate desde,
        LocalDate hasta,
        int pagina
    ) {
        String balanza = nodo.getNombre();
        StringBuilder url = new StringBuilder(nodo.getUrlApi())
            .append("/pesajes?fechaInicio=")
            .append(desde)
            .append("&fechaFin=")
            .append(hasta)
            .append("&page=")
            .append(pagina)
            .append("&pageSize=")
            .append(TAMANIO_PAGINA);
        if (matricula != null) {
            url.append("&matricula=").append(
                URLEncoder.encode(matricula, StandardCharsets.UTF_8)
            );
        }
        HttpRequest.Builder pedido = HttpRequest.newBuilder(
            URI.create(url.toString())
        )
            .timeout(config.requestTimeout())
            .header("Accept", "application/json")
            .GET();
        if (token != null) {
            pedido.header(HEADER_TOKEN, token);
        }
        // El nodo loguea la consulta con la traza de la operacion que la pide
        String traceparent = Traza.traceparentActual();
        if (traceparent != null) {
            pedido.header(Traza.HEADER, traceparent);
        }
        HttpResponse<String> respuesta;
        try {
            respuesta = http.send(
                pedido.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw noDisponible(balanza, "consulta interrumpida", e);
        } catch (IOException e) {
            throw noDisponible(
                balanza,
                "sin respuesta (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
        if (respuesta.statusCode() == 401) {
            throw noDisponible(
                balanza,
                "HTTP 401: el nodo rechazo el token (NODOS_PERIFERICOS_TOKEN)",
                null
            );
        }
        if (respuesta.statusCode() == 503) {
            throw noDisponible(balanza, "HTTP 503 (nodo apagado?)", null);
        }
        if (respuesta.statusCode() != 200) {
            throw noDisponible(balanza, "HTTP " + respuesta.statusCode(), null);
        }
        return interpretar(respuesta.body(), matricula, balanza);
    }

    /**
     * Si se consulto por matricula y el pesaje no la trae (version anterior
     * del nodo), se usa la consultada.
     */
    static Pagina interpretar(
        String cuerpo,
        String matriculaConsultada,
        String balanza
    ) {
        try (var lector = Json.createReader(new StringReader(cuerpo))) {
            JsonObject json = lector.readObject();
            JsonArray datos = json.getJsonArray("data");
            List<Pesaje> pesajes = new ArrayList<>(datos.size());
            for (JsonValue valor : datos) {
                JsonObject p = valor.asJsonObject();
                String matricula =
                    p.get("matricula") instanceof JsonString s &&
                    !s.getString().isBlank()
                        ? s.getString().strip()
                        : matriculaConsultada;
                if (matricula == null) {
                    throw new IllegalStateException("pesaje sin matricula");
                }
                BigDecimal peso = p.getJsonNumber("peso").bigDecimalValue();
                pesajes.add(
                    new Pesaje(
                        matricula,
                        Instant.parse(p.getString("timestamp")),
                        peso,
                        balanza
                    )
                );
            }
            return new Pagina(pesajes, json.getInt("totalPages"));
        } catch (RuntimeException e) {
            // JsonException, ClassCastException, NullPointerException (campo
            // faltante), DateTimeParseException...
            throw noDisponible(
                balanza,
                "respuesta ilegible (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
    }

    record Pagina(List<Pesaje> pesajes, int totalPaginas) {}

    private static ServicioNoDisponibleException noDisponible(
        String balanza,
        String motivo,
        Throwable causa
    ) {
        String mensaje =
            "Nodo de balanzas " + balanza + " no disponible: " + motivo;
        return causa == null
            ? new ServicioNoDisponibleException(
                  CodigoError.BALANZAS_NO_DISPONIBLE,
                  mensaje
              )
            : new ServicioNoDisponibleException(
                  CodigoError.BALANZAS_NO_DISPONIBLE,
                  mensaje,
                  causa
              );
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
