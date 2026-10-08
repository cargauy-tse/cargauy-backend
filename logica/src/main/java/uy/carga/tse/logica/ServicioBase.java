package uy.carga.tse.logica;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.hibernate.exception.ConstraintViolationException;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.logica.excepciones.ConflictoException;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;

/**
 * Base de los session beans que gestionan una entidad: acceso a datos con el
 * EntityManager, busqueda por id, listado paginado y traduccion de violaciones
 * de constraints a {@link ConflictoException}.
 *
 * Uso: {@code @Stateless public class EmpresaServicio extends
 * ServicioBase<Empresa>} con un constructor sin argumentos que llame a
 * {@code super(Empresa.class)}.
 *
 * Los session beans reciben y devuelven entidades (los DTOs viven en la capa
 * de servicios REST).
 */
public abstract class ServicioBase<T extends EntidadBase> {

    @PersistenceContext(unitName = "cargauyPU")
    protected EntityManager em;

    private final Class<T> clase;

    protected ServicioBase(Class<T> clase) {
        this.clase = clase;
    }

    /** @throws RecursoNoEncontradoException si no existe */
    public T obtener(UUID id) {
        T entidad = em.find(clase, id);
        if (entidad == null) {
            throw new RecursoNoEncontradoException(
                clase.getSimpleName() + " no encontrado: " + id
            );
        }
        return entidad;
    }

    /**
     * Listado paginado. La pagina empieza en 1.
     */
    public Page<T> listar(PageRequest pageRequest, List<Sort<Object>> sorts) {
        return listar(pageRequest, sorts, null);
    }

    /**
     * Listado paginado con un filtro opcional (null = sin filtro), para que
     * los beans publiquen listados filtrados. Ej:
     * {@code (cb, raiz) -> cb.equal(raiz.get("empresa").get("id"), empresaId)}.
     */
    protected Page<T> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts,
        BiFunction<CriteriaBuilder, Root<T>, Predicate> filtro
    ) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<T> consulta = cb.createQuery(clase);
        Root<T> raiz = consulta.from(clase);
        List<Order> orden = new ArrayList<>();
        for (Sort<Object> sort : sorts) {
            orden.add(
                sort.isAscending()
                    ? cb.asc(raiz.get(sort.property()))
                    : cb.desc(raiz.get(sort.property()))
            );
        }
        orden.add(cb.asc(raiz.get("id")));
        consulta.select(raiz).orderBy(orden);
        if (filtro != null) {
            consulta.where(filtro.apply(cb, raiz));
        }

        List<T> contenido = em
            .createQuery(consulta)
            .setFirstResult(
                (int) ((pageRequest.page() - 1) * pageRequest.size())
            )
            .setMaxResults(pageRequest.size())
            .getResultList();

        CriteriaQuery<Long> conteo = cb.createQuery(Long.class);
        Root<T> raizConteo = conteo.from(clase);
        conteo.select(cb.count(raizConteo));
        if (filtro != null) {
            conteo.where(filtro.apply(cb, raizConteo));
        }
        long total = em.createQuery(conteo).getSingleResult();

        return new PageRecord<>(pageRequest, contenido, total);
    }

    /** Persiste una entidad nueva. */
    protected T crear(T entidad) {
        return sincronizando(() -> {
            em.persist(entidad);
            return entidad;
        });
    }

    /** Guarda los cambios de una entidad ya existente (puede estar desligada). */
    protected T actualizar(T entidad) {
        return sincronizando(() -> em.merge(entidad));
    }

    protected void eliminar(T entidad) {
        sincronizando(() -> {
            em.remove(em.contains(entidad) ? entidad : em.merge(entidad));
            return null;
        });
    }

    /**
     * Ejecuta la operacion y hace flush, para que las violaciones de constraints
     * salten aca y no al commit (donde ya no se pueden traducir).
     */
    private <R> R sincronizando(java.util.function.Supplier<R> operacion) {
        try {
            R resultado = operacion.get();
            em.flush();
            return resultado;
        } catch (PersistenceException e) {
            throw traducir(e);
        }
    }

    private RuntimeException traducir(PersistenceException e) {
        for (Throwable causa = e; causa != null; causa = causa.getCause()) {
            if (causa instanceof ConstraintViolationException violacion) {
                switch (violacion.getKind()) {
                    case UNIQUE:
                        return new ConflictoException(
                            "Ya existe un registro con el mismo valor en un campo unico",
                            e
                        );
                    case FOREIGN_KEY:
                        return new ConflictoException(
                            "La operacion viola una relacion con otros datos " +
                                "(referencia inexistente o registro en uso)",
                            e
                        );
                    default:
                        return e;
                }
            }
            if (causa.getCause() == causa) {
                break;
            }
        }
        return e;
    }
}
