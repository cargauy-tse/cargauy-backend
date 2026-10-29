package uy.carga.tse.logica.viaje;

import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import java.io.StringReader;
import java.util.UUID;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

/**
 * Mensaje del topico viaje-finalizado: el viaje de la guia termino con ese
 * fin y hay que auditarlo. Se publica al registrar el fin (del chofer o
 * autogenerado), al reemplazar un fin autogenerado por el del chofer y al
 * llegar un evento sin conexion despues de un fin autogenerado. La clave del
 * mensaje es el id de la guia.
 *
 * @param finId el fin con el que se audita. Si cuando se procesa la guia ya
 *              tiene otro fin, el mensaje esta obsoleto: hay otro mas nuevo
 *              con el fin actual
 */
public record ViajeFinalizado(UUID guiaId, UUID finId) {
    public String aJson() {
        return Json.createObjectBuilder()
            .add("guiaId", guiaId.toString())
            .add("finId", finId.toString())
            .build()
            .toString();
    }

    /** @throws MensajeInvalidoException si el mensaje no respeta el formato */
    public static ViajeFinalizado desdeJson(String json) {
        if (json == null) {
            throw new MensajeInvalidoException("el mensaje no tiene value");
        }
        JsonObject objeto;
        try (JsonReader lector = Json.createReader(new StringReader(json))) {
            objeto = lector.readObject();
        } catch (JsonException e) {
            throw new MensajeInvalidoException("no es un objeto JSON", e);
        }
        return new ViajeFinalizado(
            uuid(objeto, "guiaId"),
            uuid(objeto, "finId")
        );
    }

    private static UUID uuid(JsonObject objeto, String campo) {
        if (!(objeto.get(campo) instanceof JsonString texto)) {
            throw new MensajeInvalidoException(
                "falta " + campo + " o no es un texto"
            );
        }
        try {
            return UUID.fromString(texto.getString());
        } catch (IllegalArgumentException e) {
            throw new MensajeInvalidoException(campo + " no es un UUID", e);
        }
    }
}
