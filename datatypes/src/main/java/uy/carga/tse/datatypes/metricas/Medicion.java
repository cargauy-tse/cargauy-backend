package uy.carga.tse.datatypes.metricas;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Contadores en memoria de un componente (ver {@link MedicionDto}). Esta en
 * datatypes porque la usan los dos deployments, la logica y la ingesta, que
 * no comparten otro modulo. No es un bean: la crea y la guarda quien mide.
 * <p>
 * Es thread-safe: la escriben los hilos que procesan y la lee quien arma la
 * foto. Sumar es barato ({@link LongAdder}); las latencias se guardan en una
 * ventana circular de las ultimas {@link #TAMANIO_VENTANA} y los percentiles
 * se calculan recien al pedir la foto.
 */
public class Medicion {

    public static final int TAMANIO_VENTANA = 1024;

    private final LongAdder procesados = new LongAdder();
    private final LongAdder descartados = new LongAdder();
    private final Map<String, LongAdder> errores = new ConcurrentHashMap<>();
    private final Ventana latencias = new Ventana(TAMANIO_VENTANA);
    private final Ventana demoras = new Ventana(TAMANIO_VENTANA);

    // volatile: lo escribe el hilo del consumidor y lo lee quien arma la foto
    private volatile Long lag;

    /** Una unidad de trabajo terminada bien, con su duracion. */
    public void procesado(long nanos) {
        procesados(1, nanos);
    }

    /**
     * Varias unidades terminadas juntas (ej. un lote): suma {@code cantidad}
     * y registra una sola duracion.
     */
    public void procesados(int cantidad, long nanos) {
        procesados.add(cantidad);
        latencias.agregar(nanos);
    }

    /** Un mensaje invalido que se salteo: cuenta tambien como error. */
    public void descartado(String tipo) {
        descartados.increment();
        error(tipo);
    }

    public void error(String tipo) {
        errores.computeIfAbsent(tipo, t -> new LongAdder()).increment();
    }

    public void error(Throwable error) {
        error(error.getClass().getSimpleName());
    }

    /** Las negativas (relojes desfasados) cuentan como cero. */
    public void demora(Duration demora) {
        demoras.agregar(Math.max(0, demora.toNanos()));
    }

    /** @param lag null si no se sabe */
    public void lag(Long lag) {
        this.lag = lag;
    }

    public MedicionDto foto() {
        Map<String, Long> porTipo = new TreeMap<>();
        errores.forEach((tipo, cuenta) -> porTipo.put(tipo, cuenta.sum()));
        return new MedicionDto(
            procesados.sum(),
            descartados.sum(),
            porTipo,
            latencias.percentiles(),
            demoras.percentiles(),
            lag
        );
    }

    /**
     * La foto como mapa de tipos simples (Long, Double, String, Map), para
     * guardarla en Mongo sin que datatypes dependa del driver: un
     * {@code org.bson.Document} se arma y se lee como un Map.
     */
    public static Map<String, Object> aMapa(MedicionDto foto) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        mapa.put("procesados", foto.procesados());
        mapa.put("descartados", foto.descartados());
        mapa.put("errores", new LinkedHashMap<>(foto.errores()));
        mapa.put("latenciaMs", aMapa(foto.latenciaMs()));
        mapa.put("demoraMs", aMapa(foto.demoraMs()));
        mapa.put("lag", foto.lag());
        return mapa;
    }

    /** Inversa de {@link #aMapa(MedicionDto)}. */
    public static MedicionDto desdeMapa(Map<String, ?> mapa) {
        Map<String, Long> errores = new TreeMap<>();
        if (mapa.get("errores") instanceof Map<?, ?> porTipo) {
            porTipo.forEach((tipo, cuenta) ->
                errores.put(String.valueOf(tipo), entero(cuenta))
            );
        }
        Object lag = mapa.get("lag");
        return new MedicionDto(
            entero(mapa.get("procesados")),
            entero(mapa.get("descartados")),
            errores,
            latencia(mapa.get("latenciaMs")),
            latencia(mapa.get("demoraMs")),
            lag == null ? null : entero(lag)
        );
    }

    private static Map<String, Object> aMapa(LatenciaDto latencia) {
        if (latencia == null) {
            return null;
        }
        Map<String, Object> mapa = new LinkedHashMap<>();
        mapa.put("muestras", latencia.muestras());
        mapa.put("p50", latencia.p50());
        mapa.put("p95", latencia.p95());
        mapa.put("p99", latencia.p99());
        mapa.put("max", latencia.max());
        return mapa;
    }

    private static LatenciaDto latencia(Object valor) {
        if (!(valor instanceof Map<?, ?> mapa)) {
            return null;
        }
        Map<String, Object> campos = new HashMap<>();
        mapa.forEach((clave, v) -> campos.put(String.valueOf(clave), v));
        return new LatenciaDto(
            entero(campos.get("muestras")),
            decimal(campos.get("p50")),
            decimal(campos.get("p95")),
            decimal(campos.get("p99")),
            decimal(campos.get("max"))
        );
    }

    private static long entero(Object valor) {
        return valor instanceof Number n ? n.longValue() : 0;
    }

    private static double decimal(Object valor) {
        return valor instanceof Number n ? n.doubleValue() : 0;
    }

    /** Las ultimas N duraciones en nanosegundos, pisando las mas viejas. */
    static final class Ventana {

        private final long[] valores;
        private int siguiente;
        private int cantidad;

        Ventana(int tamanio) {
            valores = new long[tamanio];
        }

        synchronized void agregar(long nanos) {
            valores[siguiente] = nanos;
            siguiente = (siguiente + 1) % valores.length;
            cantidad = Math.min(cantidad + 1, valores.length);
        }

        /** Null si todavia no hay muestras. */
        LatenciaDto percentiles() {
            long[] copia;
            synchronized (this) {
                copia = Arrays.copyOf(valores, cantidad);
            }
            if (copia.length == 0) {
                return null;
            }
            Arrays.sort(copia);
            return new LatenciaDto(
                copia.length,
                milisegundos(percentil(copia, 0.50)),
                milisegundos(percentil(copia, 0.95)),
                milisegundos(percentil(copia, 0.99)),
                milisegundos(copia[copia.length - 1])
            );
        }

        /** Metodo nearest-rank sobre un arreglo ordenado. */
        static long percentil(long[] ordenados, double p) {
            int rango = (int) Math.ceil(p * ordenados.length);
            return ordenados[Math.max(0, rango - 1)];
        }

        /** Con dos decimales. */
        static double milisegundos(long nanos) {
            return Math.round(nanos / 10_000.0) / 100.0;
        }
    }
}
