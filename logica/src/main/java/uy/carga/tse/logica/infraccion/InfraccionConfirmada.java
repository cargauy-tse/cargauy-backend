package uy.carga.tse.logica.infraccion;

import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import java.io.StringReader;
import java.util.UUID;
import uy.carga.tse.logica.mensajeria.MensajeInvalidoException;

/**
 * Mensaje del topico infraccion-confirmada: un funcionario confirmo la
 * infraccion y hay que verificar si la empresa acumula una recurrente (ver
 * {@link InfraccionRecurrenteServicio#verificar}). La clave del mensaje es el
 * id de la empresa, asi las de una misma empresa se procesan en orden.
 */
public record InfraccionConfirmada(UUID infraccionId) {
    public String aJson() {
        return Json.createObjectBuilder()
            .add("infraccionId", infraccionId.toString())
            .build()
            .toString();
    }

    /** @throws MensajeInvalidoException si el mensaje no respeta el formato */
    public static InfraccionConfirmada desdeJson(String json) {
        if (json == null) {
            throw new MensajeInvalidoException("el mensaje no tiene value");
        }
        JsonObject objeto;
        try (JsonReader lector = Json.createReader(new StringReader(json))) {
            objeto = lector.readObject();
        } catch (JsonException e) {
            throw new MensajeInvalidoException("no es un objeto JSON", e);
        }
        if (!(objeto.get("infraccionId") instanceof JsonString texto)) {
            throw new MensajeInvalidoException(
                "falta infraccionId o no es un texto"
            );
        }
        try {
            return new InfraccionConfirmada(UUID.fromString(texto.getString()));
        } catch (IllegalArgumentException e) {
            throw new MensajeInvalidoException("infraccionId no es un UUID", e);
        }
    }
}
