package uy.carga.tse.datatypes.traza;

import jakarta.interceptor.AroundTimeout;
import jakarta.interceptor.InvocationContext;

/**
 * Le da a cada corrida de un timer (@Schedule / @Timeout) su propia traza,
 * para que sus logs y lo que dispare (mensajes de Kafka, llamadas a nodos)
 * compartan un traceId. Se aplica con
 * {@code @Interceptors(InterceptorTraza.class)} en el bean del timer.
 */
public class InterceptorTraza {

    @AroundTimeout
    public Object alVencer(InvocationContext contexto) throws Exception {
        try (Traza.Ambito _ = Traza.iniciar()) {
            return contexto.proceed();
        }
    }
}
