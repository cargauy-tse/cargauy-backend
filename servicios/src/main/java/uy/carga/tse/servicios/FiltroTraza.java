package uy.carga.tse.servicios;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.traza.Traza;

/**
 * Le da a cada request la traza que trae en {@code traceparent} (la app
 * movil, por ejemplo) o una nueva, para que todos los logs que genere tengan
 * el mismo traceId. La traza sigue en lo que la request encole para Kafka
 * (ColaMensajes) y en las llamadas a los nodos perifericos.
 * <p>
 * Devuelve el traceId en {@code X-Trace-Id} y loguea cada request con su
 * resultado y duracion, salvo los health checks. Es un filtro de servlet y
 * no de JAX-RS para cubrir tambien las respuestas que no pasan por los
 * filtros de JAX-RS.
 */
@WebFilter(urlPatterns = "/*")
public class FiltroTraza extends HttpFilter {

    private static final Logger log = LoggerFactory.getLogger(
        FiltroTraza.class
    );

    @Override
    protected void doFilter(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain cadena
    ) throws IOException, ServletException {
        try (
            Traza.Ambito _ = Traza.continuar(
                request.getHeader(Traza.HEADER)
            )
        ) {
            response.setHeader(Traza.HEADER_RESPUESTA, Traza.traceIdActual());
            long inicio = System.nanoTime();
            boolean completa = false;
            try {
                cadena.doFilter(request, response);
                completa = true;
            } finally {
                registrar(request, response, inicio, completa);
            }
        }
    }

    private static void registrar(
        HttpServletRequest request,
        HttpServletResponse response,
        long inicio,
        boolean completa
    ) {
        String ruta = request.getRequestURI();
        if (ruta.contains("/health/")) {
            return;
        }
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        if (!completa) {
            log.warn(
                "{} {} fallo sin respuesta ({} ms)",
                request.getMethod(),
                ruta,
                ms
            );
        } else if (response.getStatus() >= 500) {
            log.warn(
                "{} {} -> {} ({} ms)",
                request.getMethod(),
                ruta,
                response.getStatus(),
                ms
            );
        } else {
            log.info(
                "{} {} -> {} ({} ms)",
                request.getMethod(),
                ruta,
                response.getStatus(),
                ms
            );
        }
    }
}
