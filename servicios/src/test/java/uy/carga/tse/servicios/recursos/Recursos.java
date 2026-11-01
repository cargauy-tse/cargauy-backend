package uy.carga.tse.servicios.recursos;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.List;
import org.mockito.Mockito;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;

/** Dobles comunes para los tests de los recursos. */
final class Recursos {

    static final String BASE = "http://localhost:8080/api";

    private Recursos() {}

    /** Primera pagina de 20 con el contenido dado. */
    static <T> Page<T> pagina(List<T> contenido) {
        return new PageRecord<>(
            PageRequest.ofPage(1, 20, true),
            contenido,
            contenido.size()
        );
    }

    static PaginacionParams params(String... sort) {
        PaginacionParams params = new PaginacionParams();
        params.setSort(List.of(sort));
        return params;
    }

    /**
     * UriInfo de una request a {@code BASE + ruta}: los builders concatenan
     * los segmentos de {@code path(...)}, como el de JAX-RS.
     */
    static UriInfo uriInfo(String ruta) {
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getAbsolutePathBuilder()).thenAnswer(i ->
            uriBuilder(BASE + ruta)
        );
        when(uriInfo.getBaseUriBuilder()).thenAnswer(i -> uriBuilder(BASE));
        return uriInfo;
    }

    private static UriBuilder uriBuilder(String base) {
        StringBuilder uri = new StringBuilder(base);
        UriBuilder[] builder = new UriBuilder[1];
        builder[0] = mock(UriBuilder.class, i -> {
            if (i.getMethod().getName().equals("path")) {
                Object segmento = i.getArgument(0);
                uri.append('/').append(
                    segmento instanceof Class<?> clase
                        ? clase.getAnnotation(Path.class).value()
                        : segmento.toString()
                );
                return builder[0];
            }
            if (i.getMethod().getName().equals("build")) {
                return URI.create(uri.toString().replaceAll("(?<!:)//", "/"));
            }
            return Mockito.RETURNS_DEFAULTS.answer(i);
        });
        return builder[0];
    }
}
