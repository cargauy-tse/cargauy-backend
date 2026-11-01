package uy.carga.tse.logica.testsupport;

import java.lang.reflect.Field;

/**
 * Lee campos privados de beans que no los exponen (ej. los consumidores que
 * arma un singleton de arranque).
 */
public final class Campos {

    private Campos() {}

    @SuppressWarnings("unchecked")
    public static <T> T leer(Object objeto, String nombre) {
        Class<?> clase = objeto.getClass();
        while (clase != null) {
            try {
                Field campo = clase.getDeclaredField(nombre);
                campo.setAccessible(true);
                return (T) campo.get(objeto);
            } catch (NoSuchFieldException e) {
                clase = clase.getSuperclass();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalArgumentException(
            objeto.getClass().getSimpleName() + " no tiene el campo " + nombre
        );
    }
}
