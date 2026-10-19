package uy.carga.tse.entidades;

import java.lang.reflect.Member;
import java.util.EnumSet;
import java.util.UUID;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;
import org.hibernate.generator.GeneratorCreationContext;

/** Generador de {@link UuidAsignable}: respeta el id si ya esta asignado. */
public class GeneradorUuidAsignable implements BeforeExecutionGenerator {

    public GeneradorUuidAsignable(
        UuidAsignable config,
        Member miembro,
        GeneratorCreationContext contexto
    ) {}

    @Override
    public Object generate(
        SharedSessionContractImplementor session,
        Object owner,
        Object currentValue,
        EventType eventType
    ) {
        return currentValue != null ? currentValue : UUID.randomUUID();
    }

    @Override
    public EnumSet<EventType> getEventTypes() {
        return EventTypeSets.INSERT_ONLY;
    }

    // Sin esto Hibernate no le pasa el id asignado (currentValue llega null)
    @Override
    public boolean allowAssignedIdentifiers() {
        return true;
    }
}
