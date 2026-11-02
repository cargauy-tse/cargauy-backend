package uy.carga.tse.logica.metricas;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;

/**
 * Metricas en memoria de esta instancia de la logica, una {@link Medicion}
 * por componente: cada grupo de consumidor de Kafka y {@link #API}. Se
 * pierden al reiniciar: los contadores cuentan desde {@link #inicio()}.
 */
@ApplicationScoped
public class RegistroMetricas {

    /** Las requests a la API REST (las cuenta FiltroMetricas en servicios). */
    public static final String API = "api";

    private final Map<String, Medicion> mediciones = new ConcurrentHashMap<>();
    private final Instant inicio = Instant.now();
    private String instancia;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        instancia = nombreInstancia(entorno);
    }

    /** La del componente, creandola la primera vez. */
    public Medicion medicion(String componente) {
        return mediciones.computeIfAbsent(componente, c -> new Medicion());
    }

    public Map<String, MedicionDto> fotos() {
        Map<String, MedicionDto> fotos = new TreeMap<>();
        mediciones.forEach((componente, medicion) ->
            fotos.put(componente, medicion.foto())
        );
        return fotos;
    }

    public Instant inicio() {
        return inicio;
    }

    public String instancia() {
        return instancia;
    }

    /**
     * HOSTNAME (lo define Docker y la mayoria de las plataformas), si no el
     * nombre del nodo de WildFly o el del host. Mismo criterio que
     * PublicadorMetricas en ingesta-tracking.
     */
    static String nombreInstancia(Function<String, String> entorno) {
        String host = entorno.apply("HOSTNAME");
        if (host != null && !host.isBlank()) {
            return host.strip();
        }
        String nodo = System.getProperty("jboss.node.name");
        if (nodo != null && !nodo.isBlank()) {
            return nodo;
        }
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            return "logica";
        }
    }
}
