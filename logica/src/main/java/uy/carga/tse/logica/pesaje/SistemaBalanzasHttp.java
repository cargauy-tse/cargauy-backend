package uy.carga.tse.logica.pesaje;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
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
import java.util.function.Function;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.autenticacion.gubuy.CircuitBreaker;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

/**
 * Cliente REST del nodo periferico de balanzas (repo sistema-balanzas):
 * {@code GET /pesajes?fechaInicio&fechaFin[&matricula]&page&pageSize}.
 * Recorre todas las paginas y devuelve los pesajes juntos.
 * <p>
 * Resiliencia (AC10): timeouts de conexion y de pedido, reintentos por
 * pagina (la consulta es de solo lectura) y circuit breaker compartido por
 * todas las consultas. Cualquier falla (timeout, red, HTTP distinto de 200,
 * JSON ilegible) es {@link ServicioNoDisponibleException} con
 * BALANZAS_NO_DISPONIBLE: si falla una pagina falla la consulta entera, para
 * no auditar con datos incompletos.
 */
@ApplicationScoped
public class SistemaBalanzasHttp implements SistemaBalanzas {

    // Maximo que acepta el nodo
    static final int TAMANIO_PAGINA = 100;
    static final long PAUSA_ENTRE_INTENTOS_MS = 500;

    private static final Logger log = LoggerFactory.getLogger(
        SistemaBalanzasHttp.class
    );

    Clock reloj = Clock.systemUTC();
    LongConsumer pausa = SistemaBalanzasHttp::dormir;

    BalanzasConfig config;
    HttpClient http;
    CircuitBreaker breaker;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        config = BalanzasConfig.fromLookup(entorno);
        http = HttpClient.newBuilder()
            .connectTimeout(config.connectTimeout())
            .build();
        breaker = new CircuitBreaker(
            config.breakerFallas(),
            config.breakerAbierto(),
            reloj,
            CodigoError.BALANZAS_NO_DISPONIBLE,
            "Sistema de balanzas"
        );
        if (config.configurado()) {
            log.info("Sistema de balanzas: {}", config.url());
        } else {
            log.info("Sistema de balanzas: sin BALANZAS_URL, no se consulta");
        }
    }

    @Override
    public boolean configurado() {
        return config.configurado();
    }

    @Override
    public List<Pesaje> pesajes(LocalDate desde, LocalDate hasta) {
        return todasLasPaginas(null, desde, hasta);
    }

    @Override
    public List<Pesaje> pesajesDe(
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
        return todasLasPaginas(matricula.strip(), desde, hasta);
    }

    private List<Pesaje> todasLasPaginas(
        String matricula,
        LocalDate desde,
        LocalDate hasta
    ) {
        if (!config.configurado()) {
            throw new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "El sistema de balanzas no esta configurado (BALANZAS_URL)"
            );
        }
        if (hasta.isBefore(desde)) {
            throw new ValidacionNegocioException(
                CodigoError.DATOS_INVALIDOS,
                "El rango termina antes de empezar: " + desde + " " + hasta
            );
        }
        List<Pesaje> pesajes = new ArrayList<>();
        int pagina = 1;
        int totalPaginas;
        do {
            Pagina resultado = conReintentos(matricula, desde, hasta, pagina);
            pesajes.addAll(resultado.pesajes());
            totalPaginas = resultado.totalPaginas();
            pagina++;
        } while (pagina <= totalPaginas);
        return pesajes;
    }

    private Pagina conReintentos(
        String matricula,
        LocalDate desde,
        LocalDate hasta,
        int pagina
    ) {
        ServicioNoDisponibleException ultima = null;
        for (int intento = 1; intento <= config.intentos(); intento++) {
            try {
                return breaker.execute(() ->
                    consultar(matricula, desde, hasta, pagina)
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
                    "Sistema de balanzas: intento {}/{} fallido ({})",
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
        String matricula,
        LocalDate desde,
        LocalDate hasta,
        int pagina
    ) {
        StringBuilder url = new StringBuilder(config.url())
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
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(url.toString()))
            .timeout(config.requestTimeout())
            .header("Accept", "application/json")
            .GET()
            .build();
        HttpResponse<String> respuesta;
        try {
            respuesta = http.send(
                pedido,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw noDisponible("consulta interrumpida", e);
        } catch (IOException e) {
            throw noDisponible(
                "sin respuesta (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
        if (respuesta.statusCode() != 200) {
            throw noDisponible("HTTP " + respuesta.statusCode(), null);
        }
        return interpretar(respuesta.body(), matricula);
    }

    /**
     * Si se consulto por matricula y el pesaje no la trae (version anterior
     * del nodo), se usa la consultada.
     */
    static Pagina interpretar(String cuerpo, String matriculaConsultada) {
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
                        peso
                    )
                );
            }
            return new Pagina(pesajes, json.getInt("totalPages"));
        } catch (RuntimeException e) {
            // JsonException, ClassCastException, NullPointerException (campo
            // faltante), DateTimeParseException...
            throw noDisponible(
                "respuesta ilegible (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
    }

    record Pagina(List<Pesaje> pesajes, int totalPaginas) {}

    private static ServicioNoDisponibleException noDisponible(
        String motivo,
        Throwable causa
    ) {
        String mensaje = "Sistema de balanzas no disponible: " + motivo;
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
