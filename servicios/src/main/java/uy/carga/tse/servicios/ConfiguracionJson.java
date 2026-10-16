package uy.carga.tse.servicios;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;
import jakarta.json.bind.JsonbConfig;
import jakarta.ws.rs.ext.ContextResolver;
import jakarta.ws.rs.ext.Provider;

/**
 * Configura JSON-B para que los campos null se serialicen como null (por
 * defecto se omiten y el cliente los ve como undefined) y los DTOs salgan con
 * los campos en el orden en que se declaran (ver {@link SerializadorRecords}).
 */
@Provider
public class ConfiguracionJson implements ContextResolver<Jsonb> {

    private final Jsonb jsonb = JsonbBuilder.create(
        new JsonbConfig()
            .withNullValues(true)
            .withSerializers(new SerializadorRecords())
    );

    @Override
    public Jsonb getContext(Class<?> tipo) {
        return jsonb;
    }
}
