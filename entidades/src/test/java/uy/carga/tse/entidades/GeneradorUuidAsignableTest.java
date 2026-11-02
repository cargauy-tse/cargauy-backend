package uy.carga.tse.entidades;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;
import org.junit.jupiter.api.Test;

class GeneradorUuidAsignableTest {

    private final GeneradorUuidAsignable generador = new GeneradorUuidAsignable(
        null,
        null,
        null
    );

    @Test
    void respetaElIdAsignado() {
        UUID asignado = UUID.randomUUID();

        assertEquals(
            asignado,
            generador.generate(null, null, asignado, EventType.INSERT)
        );
    }

    @Test
    void generaUnIdSiNoVieneAsignado() {
        assertInstanceOf(
            UUID.class,
            generador.generate(null, null, null, EventType.INSERT)
        );
    }

    @Test
    void lePideAHibernateElIdAsignado() {
        assertTrue(generador.allowAssignedIdentifiers());
    }

    @Test
    void soloGeneraAlInsertar() {
        assertEquals(EventTypeSets.INSERT_ONLY, generador.getEventTypes());
    }
}
