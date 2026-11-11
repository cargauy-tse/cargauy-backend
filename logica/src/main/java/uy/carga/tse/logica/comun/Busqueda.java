package uy.carga.tse.logica.comun;

import java.text.Normalizer;
import java.util.Locale;

/** Busquedas de texto de los listados. */
public final class Busqueda {

    /** Patron de una busqueda vacia: matchea cualquier texto. */
    public static final String SIN_FILTRO = "%";

    private Busqueda() {}

    /**
     * Patron LIKE (en minusculas y sin tildes) para buscar el texto dentro de
     * un campo; {@link #SIN_FILTRO} si el texto esta vacio. Escapa los comodines del usuario
     * con '\\', asi que la consulta tiene que usar {@code escape '\\'}.
     */
    public static String patron(String texto) {
        if (texto == null || texto.isBlank()) {
            return SIN_FILTRO;
        }
        String normalizado = Normalizer.normalize(
            texto.strip(),
            Normalizer.Form.NFD
        )
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
        return "%" + normalizado + "%";
    }
}
