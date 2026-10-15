package uy.carga.tse.servicios;

import jakarta.json.bind.JsonbException;
import jakarta.json.bind.serializer.JsonbSerializer;
import jakarta.json.bind.serializer.SerializationContext;
import jakarta.json.stream.JsonGenerator;
import java.lang.reflect.RecordComponent;

/**
 * Serializa los records (los DTOs) con los campos en el orden en que se
 * declaran. JSON-B solo ofrece orden alfabetico, inverso o "cualquiera" (que en
 * Yasson no es el de declaracion).
 * <p>
 * No aplica las anotaciones de JSON-B de los componentes ({@code @JsonbProperty},
 * {@code @JsonbTransient}, ...): los DTOs no las usan. Los null se escriben
 * como null, igual que con {@code withNullValues(true)}.
 */
public class SerializadorRecords implements JsonbSerializer<Record> {

    @Override
    public void serialize(
        Record record,
        JsonGenerator generador,
        SerializationContext contexto
    ) {
        generador.writeStartObject();
        for (RecordComponent componente : record
            .getClass()
            .getRecordComponents()) {
            Object valor = valor(record, componente);
            if (valor == null) {
                generador.writeNull(componente.getName());
            } else {
                contexto.serialize(componente.getName(), valor, generador);
            }
        }
        generador.writeEnd();
    }

    private static Object valor(Record record, RecordComponent componente) {
        try {
            return componente.getAccessor().invoke(record);
        } catch (ReflectiveOperationException e) {
            throw new JsonbException(
                "No se pudo leer " +
                    record.getClass().getSimpleName() +
                    "." +
                    componente.getName(),
                e
            );
        }
    }
}
