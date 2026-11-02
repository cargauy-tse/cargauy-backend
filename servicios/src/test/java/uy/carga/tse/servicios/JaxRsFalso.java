package uy.carga.tse.servicios;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;

/**
 * Implementacion minima de JAX-RS para los tests: en runtime la da WildFly.
 * {@code Cookie}, {@code NewCookie} y {@code Response} la piden al cargarse o
 * al construirse.
 * <p>
 * El builder es un mock que se devuelve a si mismo; {@code build()} arma una
 * {@link Response} con lo que se le paso desde el {@code build()} anterior
 * (estado, entidad, encabezados, cookies y Location), para poder revisarla.
 */
public final class JaxRsFalso {

    private JaxRsFalso() {}

    /** Instala el delegado y devuelve el builder que usa {@code Response}. */
    public static Response.ResponseBuilder instalar() {
        RuntimeDelegate delegado = mock(RuntimeDelegate.class);
        Response.ResponseBuilder builder = mock(
            Response.ResponseBuilder.class,
            Mockito.RETURNS_SELF
        );
        int[] desde = { 0 };
        when(builder.build()).thenAnswer(i -> {
            List<Invocation> todas = List.copyOf(
                Mockito.mockingDetails(builder).getInvocations()
            );
            List<Invocation> propias = todas.subList(desde[0], todas.size());
            desde[0] = todas.size();
            return respuesta(propias);
        });
        when(delegado.createResponseBuilder()).thenReturn(builder);
        when(delegado.createHeaderDelegate(any())).thenAnswer(i ->
            mock(RuntimeDelegate.HeaderDelegate.class)
        );
        RuntimeDelegate.setInstance(delegado);
        return builder;
    }

    /** Codigo de estado con el que se armo la respuesta, en cualquier variante. */
    public static int estado(Response.ResponseBuilder builder) {
        return estado(Mockito.mockingDetails(builder).getInvocations());
    }

    private static int estado(java.util.Collection<Invocation> invocaciones) {
        return invocaciones
            .stream()
            .filter(i -> i.getMethod().getName().equals("status"))
            .map(i -> i.getArgument(0))
            .map(arg ->
                arg instanceof Response.StatusType tipo
                    ? tipo.getStatusCode()
                    : (Integer) arg
            )
            .reduce((primero, ultimo) -> ultimo)
            .orElseThrow();
    }

    private static Response respuesta(List<Invocation> invocaciones) {
        int estado = estado(invocaciones);
        Object entidad = null;
        URI ubicacion = null;
        MultivaluedMap<String, Object> encabezados = new MultivaluedHashMap<>();
        Map<String, NewCookie> cookies = new LinkedHashMap<>();
        for (Invocation i : invocaciones) {
            switch (i.getMethod().getName()) {
                case "entity" -> entidad = i.getArgument(0);
                case "location" -> {
                    ubicacion = i.getArgument(0);
                    encabezados.putSingle(HttpHeaders.LOCATION, ubicacion);
                }
                case "type" -> encabezados.putSingle(
                    HttpHeaders.CONTENT_TYPE,
                    i.getArgument(0)
                );
                case "header" -> encabezados.add(
                    i.getArgument(0),
                    i.getArgument(1)
                );
                case "cookie" -> {
                    for (Object c : (Object[]) i.getRawArguments()[0]) {
                        NewCookie cookie = (NewCookie) c;
                        cookies.put(cookie.getName(), cookie);
                    }
                }
                default -> {
                    // status y build ya se consideraron
                }
            }
        }
        Object entidadFinal = entidad;
        URI ubicacionFinal = ubicacion;
        return mock(
            Response.class,
            i ->
                switch (i.getMethod().getName()) {
                    case "getStatus" -> estado;
                    case "getStatusInfo" -> Response.Status.fromStatusCode(
                        estado
                    );
                    case "getEntity" -> entidadFinal;
                    case "hasEntity" -> entidadFinal != null;
                    case "getLocation" -> ubicacionFinal;
                    case "getHeaders", "getMetadata" -> encabezados;
                    case "getCookies" -> cookies;
                    case "getHeaderString" -> {
                        List<Object> valores = encabezados.get(
                            (String) i.getArgument(0)
                        );
                        yield valores == null
                            ? null
                            : valores
                                  .stream()
                                  .map(String::valueOf)
                                  .collect(Collectors.joining(","));
                    }
                    default -> Mockito.RETURNS_DEFAULTS.answer(i);
                }
        );
    }
}
