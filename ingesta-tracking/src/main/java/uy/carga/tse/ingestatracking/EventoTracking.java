package uy.carga.tse.ingestatracking;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonException;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import java.io.StringReader;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

/**
 * Posicion de un vehiculo en un instante
 * {@code { matricula, timestamp (ISO-8601), geom (GeoJSON Point), proveedor }}.
 * {@code proveedor} es el nombre del nodo de tracking que lo publico (todos
 * los nodos comparten el mismo usuario de Kafka). Es opcional, para no
 * rechazar los eventos de nodos que todavia no lo mandan; null si no vino.
 */
record EventoTracking(
    String matricula,
    Instant timestamp,
    double longitud,
    double latitud,
    String proveedor
) {
    EventoTracking(
        String matricula,
        Instant timestamp,
        double longitud,
        double latitud
    ) {
        this(matricula, timestamp, longitud, latitud, null);
    }

    /**
     * Id del documento en Mongo. Kafka entrega at-least-once: el
     * mismo evento recibido dos veces da el mismo id y Mongo rechaza el
     * segundo.
     */
    String id() {
        return matricula + "_" + timestamp;
    }

    /**
     * Parsea el value de un mensaje de Kafka. El timestamp se trunca a
     * milisegundos, que es la precision de las fechas de Mongo, para que el id
     * no dependa de como lo serializo el productor.
     *
     * @throws EventoInvalidoException si el mensaje no respeta el formato
     */
    static EventoTracking desdeJson(String json) {
        if (json == null) {
            throw new EventoInvalidoException("el mensaje no tiene value");
        }
        JsonObject objeto;
        try (JsonReader lector = Json.createReader(new StringReader(json))) {
            objeto = lector.readObject();
        } catch (JsonException e) {
            throw new EventoInvalidoException("no es un objeto JSON", e);
        }

        String matricula = texto(objeto, "matricula");
        if (matricula.isBlank()) {
            throw new EventoInvalidoException("la matricula esta vacia");
        }

        Instant timestamp;
        try {
            timestamp = Instant.parse(texto(objeto, "timestamp")).truncatedTo(
                ChronoUnit.MILLIS
            );
        } catch (DateTimeParseException e) {
            throw new EventoInvalidoException("el timestamp no es ISO-8601", e);
        }

        if (!(objeto.get("geom") instanceof JsonObject geom)) {
            throw new EventoInvalidoException("falta geom o no es un objeto");
        }
        if (!"Point".equals(texto(geom, "type"))) {
            throw new EventoInvalidoException("geom no es un Point");
        }
        if (
            !(geom.get("coordinates") instanceof JsonArray coordenadas) ||
            coordenadas.size() != 2 ||
            !(coordenadas.get(0) instanceof JsonNumber longitud) ||
            !(coordenadas.get(1) instanceof JsonNumber latitud)
        ) {
            throw new EventoInvalidoException(
                "geom.coordinates no es [longitud, latitud]"
            );
        }
        double lon = longitud.doubleValue();
        double lat = latitud.doubleValue();
        if (lon < -180 || lon > 180 || lat < -90 || lat > 90) {
            throw new EventoInvalidoException(
                "coordenadas fuera de rango: [" + lon + ", " + lat + "]"
            );
        }

        String proveedor = null;
        if (objeto.containsKey("proveedor")) {
            proveedor = texto(objeto, "proveedor").strip();
            if (proveedor.isEmpty()) {
                throw new EventoInvalidoException("el proveedor esta vacio");
            }
        }

        return new EventoTracking(matricula, timestamp, lon, lat, proveedor);
    }

    private static String texto(JsonObject objeto, String campo) {
        if (objeto.get(campo) instanceof JsonString valor) {
            return valor.getString();
        }
        throw new EventoInvalidoException(
            "falta el campo " + campo + " o no es texto"
        );
    }
}
