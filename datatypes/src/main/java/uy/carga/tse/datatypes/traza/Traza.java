package uy.carga.tse.datatypes.traza;

import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * Identificador de correlacion de una operacion, en el formato de W3C Trace
 * Context: viaja entre componentes en el header {@code traceparent}
 * ({@code 00-<traceId>-<spanId>-01}) y se escribe en cada log como
 * {@code traceId} / {@code spanId} (MDC de SLF4J, que el formatter JSON de
 * WildFly incluye).
 * <p>
 * El {@code traceId} es el mismo para toda la operacion, en todos los
 * componentes; el {@code spanId} identifica el tramo que la procesa en este
 * componente (una request, un mensaje de Kafka, una corrida de un timer).
 */
public final class Traza {

    /** Header HTTP y de Kafka por el que viaja la traza. */
    public static final String HEADER = "traceparent";

    /** Header de las respuestas HTTP con el traceId, para depurar. */
    public static final String HEADER_RESPUESTA = "X-Trace-Id";

    public static final String MDC_TRACE_ID = "traceId";
    public static final String MDC_SPAN_ID = "spanId";

    private static final Pattern TRACEPARENT = Pattern.compile(
        "([0-9a-f]{2})-([0-9a-f]{32})-([0-9a-f]{16})-[0-9a-f]{2}(-.*)?"
    );
    private static final String TRACE_ID_NULO = "0".repeat(32);
    private static final String SPAN_ID_NULO = "0".repeat(16);
    private static final HexFormat HEX = HexFormat.of();

    private Traza() {}

    /**
     * Activa en el hilo actual un tramo nuevo de la operacion que viene en
     * {@code traceparent}, o de una operacion nueva si es null o invalido.
     * Al cerrar el ambito se restaura lo que habia antes.
     */
    public static Ambito continuar(String traceparent) {
        String traceId = traceId(traceparent);
        return activar(traceId != null ? traceId : nuevoTraceId());
    }

    /** Activa en el hilo actual una operacion nueva. */
    public static Ambito iniciar() {
        return activar(nuevoTraceId());
    }

    /**
     * El {@code traceparent} para mandar a otro componente: la operacion
     * activa en el hilo, con su tramo como padre. Null si no hay ninguna.
     */
    public static String traceparentActual() {
        String traceId = MDC.get(MDC_TRACE_ID);
        String spanId = MDC.get(MDC_SPAN_ID);
        if (traceId == null || spanId == null) {
            return null;
        }
        return "00-" + traceId + "-" + spanId + "-01";
    }

    /** El traceId de la operacion activa en el hilo, o null. */
    public static String traceIdActual() {
        return MDC.get(MDC_TRACE_ID);
    }

    /** El traceId de un {@code traceparent}, o null si no es valido. */
    static String traceId(String traceparent) {
        if (traceparent == null) {
            return null;
        }
        Matcher partes = TRACEPARENT.matcher(traceparent.trim());
        if (!partes.matches()) {
            return null;
        }
        String version = partes.group(1);
        String traceId = partes.group(2);
        String spanId = partes.group(3);
        // La version ff esta prohibida, y la 00 no admite campos de mas
        if (
            version.equals("ff") ||
            (version.equals("00") && partes.group(4) != null) ||
            traceId.equals(TRACE_ID_NULO) ||
            spanId.equals(SPAN_ID_NULO)
        ) {
            return null;
        }
        return traceId;
    }

    private static Ambito activar(String traceId) {
        Ambito ambito = new Ambito(MDC.get(MDC_TRACE_ID), MDC.get(MDC_SPAN_ID));
        MDC.put(MDC_TRACE_ID, traceId);
        MDC.put(MDC_SPAN_ID, nuevoSpanId());
        return ambito;
    }

    static String nuevoTraceId() {
        return aleatorio(16, TRACE_ID_NULO);
    }

    static String nuevoSpanId() {
        return aleatorio(8, SPAN_ID_NULO);
    }

    private static String aleatorio(int bytes, String nulo) {
        byte[] valor = new byte[bytes];
        String hex;
        do {
            ThreadLocalRandom.current().nextBytes(valor);
            hex = HEX.formatHex(valor);
        } while (hex.equals(nulo));
        return hex;
    }

    /**
     * Tramo activo en el hilo. Se usa con try-with-resources: al cerrarlo
     * deja el MDC como estaba (sin traza, o con la de afuera si estaba
     * anidado).
     */
    public static final class Ambito implements AutoCloseable {

        private final String traceIdAnterior;
        private final String spanIdAnterior;

        private Ambito(String traceIdAnterior, String spanIdAnterior) {
            this.traceIdAnterior = traceIdAnterior;
            this.spanIdAnterior = spanIdAnterior;
        }

        @Override
        public void close() {
            restaurar(MDC_TRACE_ID, traceIdAnterior);
            restaurar(MDC_SPAN_ID, spanIdAnterior);
        }

        private static void restaurar(String clave, String valor) {
            if (valor == null) {
                MDC.remove(clave);
            } else {
                MDC.put(clave, valor);
            }
        }
    }
}
