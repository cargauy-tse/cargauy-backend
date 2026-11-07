package uy.carga.tse.logica.nodo;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.traza.Traza;
import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/**
 * Cliente HTTP de la API de control de los nodos perifericos. Los de
 * tracking (repo sistema-tracking) y los de balanzas (repo sistema-balanzas)
 * exponen la misma: {@code GET /estado}, {@code POST /encender} y
 * {@code POST /apagar}.
 * <p>
 * Resiliencia (AC10): timeouts de conexion y de pedido, sin reintentos ni
 * circuit breaker. Un nodo que no responde queda SIN_RESPUESTA y el monitor
 * lo vuelve a consultar en el proximo chequeo; reintentar aca solo
 * demoraria la corrida y la respuesta al administrador.
 */
@ApplicationScoped
public class ClienteNodoPerifericoHttp implements ClienteNodoPeriferico {

    static final String HEADER_TOKEN = "x-admin-token";

    private static final Logger log = LoggerFactory.getLogger(
        ClienteNodoPerifericoHttp.class
    );

    NodosPerifericosConfig config;
    HttpClient http;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        config = NodosPerifericosConfig.fromLookup(entorno);
        http = HttpClient.newBuilder().connectTimeout(config.timeout()).build();
        if (config.token() == null) {
            log.warn(
                "Nodos perifericos: sin NODOS_PERIFERICOS_TOKEN, los pedidos" +
                    " van sin x-admin-token"
            );
        }
    }

    @Override
    public RespuestaNodoPeriferico estado(String urlApi) {
        return pedir(urlApi, "/estado", "GET");
    }

    @Override
    public RespuestaNodoPeriferico encender(String urlApi) {
        return pedir(urlApi, "/encender", "POST");
    }

    @Override
    public RespuestaNodoPeriferico apagar(String urlApi) {
        return pedir(urlApi, "/apagar", "POST");
    }

    private RespuestaNodoPeriferico pedir(
        String urlApi,
        String ruta,
        String metodo
    ) {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(
            URI.create(urlApi + ruta)
        )
            .timeout(config.timeout())
            .header("Accept", "application/json")
            .method(metodo, HttpRequest.BodyPublishers.noBody());
        if (config.token() != null) {
            pedido.header(HEADER_TOKEN, config.token());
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
            throw sinRespuesta("pedido interrumpido", e);
        } catch (IOException e) {
            throw sinRespuesta(
                "sin respuesta (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
        if (respuesta.statusCode() == 401) {
            throw sinRespuesta(
                "HTTP 401: el nodo rechazo el token (NODOS_PERIFERICOS_TOKEN)",
                null
            );
        }
        if (respuesta.statusCode() != 200) {
            throw sinRespuesta("HTTP " + respuesta.statusCode(), null);
        }
        return interpretar(respuesta.body());
    }

    /** {@code { nombre, estado: "ENCENDIDO" | "APAGADO", ... }} */
    static RespuestaNodoPeriferico interpretar(String cuerpo) {
        try (var lector = Json.createReader(new StringReader(cuerpo))) {
            JsonObject json = lector.readObject();
            EstadoNodoPeriferico estado = switch (json.getString("estado")) {
                case "ENCENDIDO" -> EstadoNodoPeriferico.ENCENDIDO;
                case "APAGADO" -> EstadoNodoPeriferico.APAGADO;
                default -> throw new IllegalStateException(
                    "estado desconocido"
                );
            };
            return new RespuestaNodoPeriferico(
                json.getString("nombre"),
                estado
            );
        } catch (RuntimeException e) {
            // JsonException, ClassCastException, NullPointerException (campo
            // faltante), estado desconocido...
            throw sinRespuesta(
                "respuesta ilegible (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
    }

    private static ServicioNoDisponibleException sinRespuesta(
        String detalle,
        Throwable causa
    ) {
        return new ServicioNoDisponibleException(
            CodigoError.NODO_PERIFERICO_SIN_RESPUESTA,
            "Nodo periferico: " + detalle,
            causa
        );
    }
}
