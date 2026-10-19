package uy.carga.tse.logica.archivos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.hibernate.Hibernate;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.ArchivoAdjunto;
import uy.carga.tse.entidades.EntidadBase;

/**
 * Archivos de varias entidades, ya cargados y con su URL firmada, para que los
 * mappers los usen como {@code @Context}. Los archivos se vinculan sin FK y no
 * se pueden traer con un join: se obtienen con
 * {@link ArchivoServicioLocal#adjuntos} en una sola consulta.
 */
public final class Adjuntos {

    private static final Adjuntos VACIO = new Adjuntos(Map.of());

    private record Clave(String tipoEntidad, UUID entidadId, String nombre) {}

    /** Un archivo de una relacion: su nombre y su URL firmada. */
    public record Entrada(String nombreArchivo, String url) {}

    // Por relacion, los archivos en orden de alta
    private final Map<Clave, List<Entrada>> entradas;

    private Adjuntos(Map<Clave, List<Entrada>> entradas) {
        this.entradas = entradas;
    }

    /** Sin archivos (ej. una entidad recien creada). */
    public static Adjuntos vacio() {
        return VACIO;
    }

    /**
     * Copia con un archivo ya conocido (ej. el que se acaba de subir) como el
     * de la relacion {@code nombre} de la entidad.
     */
    public Adjuntos con(
        EntidadBase entidad,
        String nombre,
        Archivo archivo,
        String url
    ) {
        Map<Clave, List<Entrada>> copia = new HashMap<>(entradas);
        copia.put(
            clave(entidad, nombre),
            List.of(new Entrada(archivo.getNombre(), url))
        );
        return new Adjuntos(copia);
    }

    /**
     * Copia con los archivos ya conocidos (ej. los que se acaban de subir) como
     * los de la relacion {@code nombre} de la entidad, en ese orden.
     */
    public Adjuntos conTodos(
        EntidadBase entidad,
        String nombre,
        List<Archivo> archivos,
        Function<Archivo, String> url
    ) {
        Map<Clave, List<Entrada>> copia = new HashMap<>(entradas);
        copia.put(
            clave(entidad, nombre),
            archivos
                .stream()
                .map(a -> new Entrada(a.getNombre(), url.apply(a)))
                .toList()
        );
        return new Adjuntos(copia);
    }

    /** A partir de los vinculos en orden de alta. */
    static Adjuntos de(
        List<ArchivoAdjunto> vinculos,
        Function<Archivo, String> url
    ) {
        Map<Clave, List<Entrada>> entradas = new HashMap<>();
        for (ArchivoAdjunto a : vinculos) {
            entradas
                .computeIfAbsent(
                    new Clave(
                        a.getTipoEntidad(),
                        a.getEntidadId(),
                        a.getNombre()
                    ),
                    c -> new ArrayList<>()
                )
                .add(
                    new Entrada(
                        a.getArchivo().getNombre(),
                        url.apply(a.getArchivo())
                    )
                );
        }
        return new Adjuntos(entradas);
    }

    /**
     * Nombre del primer archivo de la relacion, como en
     * {@link ArchivoServicioLocal#obtener}; null si no tiene.
     */
    public String nombreArchivo(EntidadBase entidad, String nombre) {
        Entrada e = primero(entidad, nombre);
        return e == null ? null : e.nombreArchivo();
    }

    /** URL firmada del primer archivo de la relacion; null si no tiene. */
    public String url(EntidadBase entidad, String nombre) {
        Entrada e = primero(entidad, nombre);
        return e == null ? null : e.url();
    }

    /** Todos los archivos de la relacion, en orden de alta. */
    public List<Entrada> todos(EntidadBase entidad, String nombre) {
        if (entidad == null) {
            return List.of();
        }
        return entradas.getOrDefault(clave(entidad, nombre), List.of());
    }

    private Entrada primero(EntidadBase entidad, String nombre) {
        List<Entrada> lista = todos(entidad, nombre);
        return lista.isEmpty() ? null : lista.getFirst();
    }

    private static Clave clave(EntidadBase entidad, String nombre) {
        return new Clave(
            Hibernate.getClass(entidad).getSimpleName(),
            entidad.getId(),
            nombre
        );
    }
}
