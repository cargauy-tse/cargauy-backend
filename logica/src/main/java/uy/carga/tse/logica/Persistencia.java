package uy.carga.tse.logica;

import jakarta.data.Order;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.impl.PageRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.hibernate.exception.ConstraintViolationException;
import uy.carga.tse.logica.excepciones.ConflictoException;

/**
 * Utilidades que comparten los session beans para hablar con los repositorios.
 */
final class Persistencia {

    private Persistencia() {}

    /** Orden pedido mas el id como desempate, para que la paginacion sea estable. */
    static <T> Order<T> orden(List<Sort<Object>> sorts) {
        List<Sort<? super T>> criterios = new ArrayList<>(sorts);
        criterios.add(Sort.asc("id"));
        return Order.by(criterios);
    }

    static <E, D> Page<D> mapear(Page<E> pagina, Function<E, D> mapeo) {
        return new PageRecord<>(
            pagina.pageRequest(),
            pagina.content().stream().map(mapeo).toList(),
            pagina.totalElements()
        );
    }

    /**
     * Ejecuta una escritura y traduce las violaciones de constraints
     * (unique, FK) a {@link ConflictoException}.
     */
    static <R> R escribiendo(Supplier<R> operacion) {
        try {
            return operacion.get();
        } catch (RuntimeException e) {
            throw traducir(e);
        }
    }

    static void escribiendo(Runnable operacion) {
        escribiendo(() -> {
            operacion.run();
            return null;
        });
    }

    private static RuntimeException traducir(RuntimeException e) {
        for (Throwable causa = e; causa != null; causa = causa.getCause()) {
            if (causa instanceof ConstraintViolationException violacion) {
                return switch (violacion.getKind()) {
                    case UNIQUE -> new ConflictoException(
                        "Ya existe un registro con el mismo valor en un campo unico",
                        e
                    );
                    case FOREIGN_KEY -> new ConflictoException(
                        "La operacion viola una relacion con otros datos " +
                            "(referencia inexistente o registro en uso)",
                        e
                    );
                    default -> e;
                };
            }
            if (causa.getCause() == causa) {
                break;
            }
        }
        return e;
    }
}
