package uy.carga.tse.servicios;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.logica.metricas.RegistroMetricas;

/**
 * Cuenta las requests a la API en {@link RegistroMetricas#API}: todas suman
 * a procesados y a la latencia, y las que terminan con 4xx o 5xx ademas a
 * errores, por codigo ("HTTP 404"). Corre tambien sobre las respuestas que
 * arman los ExceptionMappers. No cuenta los preflight, que CorsFilter
 * contesta antes de que llegue el filtro de request.
 * <p>
 * ApplicationScoped para que CDI le inyecte el registro (beans.xml en modo
 * annotated).
 */
@Provider
@ApplicationScoped
public class FiltroMetricas
    implements ContainerRequestFilter, ContainerResponseFilter
{

    static final String INICIO = "uy.carga.tse.metricas.inicio";

    @Inject
    RegistroMetricas registro;

    @Override
    public void filter(ContainerRequestContext request) {
        request.setProperty(INICIO, System.nanoTime());
    }

    @Override
    public void filter(
        ContainerRequestContext request,
        ContainerResponseContext response
    ) {
        if (!(request.getProperty(INICIO) instanceof Long inicio)) {
            return;
        }
        Medicion medicion = registro.medicion(RegistroMetricas.API);
        medicion.procesado(System.nanoTime() - inicio);
        int estado = response.getStatus();
        if (estado >= 400) {
            medicion.error("HTTP " + estado);
        }
    }
}
