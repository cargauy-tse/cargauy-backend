package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongConsumer;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.comun.Cedula;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/**
 * Cliente SOAP del nodo PDI (Servicio Basico de Informacion de la DNIC, R03).
 * Contrato en el repo sistema-pdi (wsdl/ServicioBasicoInformacion.wsdl).
 * <p>
 * Resiliencia (NFR de disponibilidad): timeouts de conexion y de pedido, reintentos
 * (la consulta es de solo lectura) y circuit breaker. Que cuenta como falla:
 * <ul>
 *   <li>Fault de cliente con {@code PERSONA_NO_ENCONTRADA} o {@code DOCUMENTO_INVALIDO}: la PDI
 *       respondio, la persona no existe. Devuelve vacio y no abre el breaker.</li>
 *   <li>Cualquier otra cosa (timeout, red, 5xx sin fault de negocio, Fault de servidor, XML
 *       ilegible): {@link ServicioNoDisponibleException} con {@code PDI_NO_DISPONIBLE}.</li>
 * </ul>
 * Sin {@code PDI_URL} delega en {@link PersonasPdiSimulada}, para seguir desarrollando sin el nodo.
 */
@ApplicationScoped
@Alternative
@Priority(200)
public class PersonasPdiSoap implements PersonasPdi {

    static final String NAMESPACE = "http://pdi.carga.uy/dnic/sbi/v1";
    static final String SOAP_ACTION = NAMESPACE + "/ObtenerPersona";
    private static final String SOAP_ENV =
        "http://schemas.xmlsoap.org/soap/envelope/";
    private static final Set<String> FAULTS_DE_NEGOCIO = Set.of(
        "PERSONA_NO_ENCONTRADA",
        "DOCUMENTO_INVALIDO"
    );
    private static final long PAUSA_ENTRE_INTENTOS_MS = 200;

    private static final Logger log = LoggerFactory.getLogger(
        PersonasPdiSoap.class
    );

    private final PdiConfig config;
    private final PersonasPdi respaldo;
    private final HttpClient http;
    private final CircuitBreaker breaker;
    private final LongConsumer pausa;

    public PersonasPdiSoap() {
        this(
            PdiConfig.fromEnv(),
            new PersonasPdiSimulada(),
            Clock.systemUTC(),
            PersonasPdiSoap::dormir
        );
    }

    PersonasPdiSoap(
        PdiConfig config,
        PersonasPdi respaldo,
        Clock clock,
        LongConsumer pausa
    ) {
        this.config = config;
        this.respaldo = respaldo;
        this.pausa = pausa;
        this.http = HttpClient.newBuilder()
            .connectTimeout(config.connectTimeout())
            .build();
        this.breaker = new CircuitBreaker(
            config.breakerFailureThreshold(),
            config.breakerOpenDuration(),
            clock,
            CodigoError.PDI_NO_DISPONIBLE,
            "PDI"
        );
        if (config.configurada()) {
            log.info("PDI SOAP: {}", config.url());
        } else {
            log.info("PDI SOAP: sin PDI_URL, se usa la PDI simulada");
        }
    }

    @Override
    public Optional<DatosPersona> obtener(String ci) {
        if (!config.configurada()) {
            return respaldo.obtener(ci);
        }
        String documento = Cedula.normalizar(ci);
        ServicioNoDisponibleException ultima = null;
        for (int intento = 1; intento <= config.intentos(); intento++) {
            try {
                return breaker.execute(() -> consultar(documento));
            } catch (ServicioNoDisponibleException e) {
                ultima = e;
                if (
                    breaker.state() == CircuitBreaker.State.OPEN ||
                    intento == config.intentos()
                ) {
                    break;
                }
                log.warn(
                    "PDI SOAP: intento {}/{} fallido ({})",
                    intento,
                    config.intentos(),
                    e.getMessage()
                );
                pausa.accept(PAUSA_ENTRE_INTENTOS_MS);
            }
        }
        throw ultima;
    }

    private Optional<DatosPersona> consultar(String documento) {
        HttpRequest pedido = HttpRequest.newBuilder(URI.create(config.url()))
            .timeout(config.requestTimeout())
            .header("Content-Type", "text/xml; charset=utf-8")
            .header("SOAPAction", "\"" + SOAP_ACTION + "\"")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    sobre(documento),
                    StandardCharsets.UTF_8
                )
            )
            .build();
        HttpResponse<byte[]> respuesta;
        try {
            respuesta = http.send(
                pedido,
                HttpResponse.BodyHandlers.ofByteArray()
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw noDisponible("consulta interrumpida", e);
        } catch (IOException e) {
            throw noDisponible(
                "sin respuesta (" + e.getClass().getSimpleName() + ")",
                e
            );
        }
        Document xml = parsear(respuesta.body(), respuesta.statusCode());
        Element fault = primero(xml.getDocumentElement(), SOAP_ENV, "Fault");
        if (fault != null) {
            return interpretarFault(fault);
        }
        if (respuesta.statusCode() != 200) {
            throw noDisponible("HTTP " + respuesta.statusCode(), null);
        }
        return Optional.of(interpretarPersona(xml));
    }

    private Optional<DatosPersona> interpretarFault(Element fault) {
        String codigo = texto(fault, null, "Codigo");
        String origen = texto(fault, null, "faultcode");
        boolean deCliente = origen != null && origen.endsWith("Client");
        if (deCliente && codigo != null && FAULTS_DE_NEGOCIO.contains(codigo)) {
            log.info("PDI SOAP: la persona no esta ({})", codigo);
            return Optional.empty();
        }
        throw noDisponible(
            "Fault " +
                (origen == null ? "?" : origen) +
                (codigo == null ? "" : " " + codigo),
            null
        );
    }

    private DatosPersona interpretarPersona(Document xml) {
        Element persona = primero(
            xml.getDocumentElement(),
            NAMESPACE,
            "Persona"
        );
        if (persona == null) {
            throw noDisponible("respuesta sin Persona", null);
        }
        try {
            String nombre = unir(
                texto(persona, NAMESPACE, "PrimerNombre"),
                texto(persona, NAMESPACE, "SegundoNombre")
            );
            String apellido = unir(
                texto(persona, NAMESPACE, "PrimerApellido"),
                texto(persona, NAMESPACE, "SegundoApellido")
            );
            String fecha = texto(persona, NAMESPACE, "FechaNacimiento");
            if (nombre.isEmpty() || apellido.isEmpty() || fecha == null) {
                throw noDisponible("respuesta incompleta", null);
            }
            // xsd:date admite zona (1990-05-17Z o -03:00): se usan solo los 10 primeros
            return new DatosPersona(
                nombre,
                apellido,
                LocalDate.parse(
                    fecha.substring(0, Math.min(10, fecha.length()))
                )
            );
        } catch (RuntimeException e) {
            if (e instanceof ServicioNoDisponibleException s) {
                throw s;
            }
            throw noDisponible("respuesta ilegible", e);
        }
    }

    private static Document parsear(byte[] cuerpo, int estado) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
            );
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            var builder = f.newDocumentBuilder();
            // sin handler el parser imprime los errores por stderr; ya se reportan como excepcion
            builder.setErrorHandler(
                new org.xml.sax.helpers.DefaultHandler() {
                    @Override
                    public void error(org.xml.sax.SAXParseException e)
                        throws org.xml.sax.SAXException {
                        throw e;
                    }

                    @Override
                    public void fatalError(org.xml.sax.SAXParseException e)
                        throws org.xml.sax.SAXException {
                        throw e;
                    }
                }
            );
            return builder.parse(new ByteArrayInputStream(cuerpo));
        } catch (Exception e) {
            throw noDisponible(
                "respuesta no es XML valido (HTTP " + estado + ")",
                e
            );
        }
    }

    static String sobre(String documento) {
        return (
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
            "<soap:Envelope xmlns:soap=\"" +
            SOAP_ENV +
            "\">" +
            "<soap:Body>" +
            "<ObtenerPersona xmlns=\"" +
            NAMESPACE +
            "\">" +
            "<NroDocumento>" +
            documento +
            "</NroDocumento>" +
            "</ObtenerPersona>" +
            "</soap:Body></soap:Envelope>"
        );
    }

    /** Primer descendiente con ese nombre local; ns null = cualquier espacio de nombres (faultcode no lo tiene). */
    private static Element primero(Element raiz, String ns, String local) {
        NodeList nodos = raiz.getElementsByTagNameNS(
            ns == null ? "*" : ns,
            local
        );
        if (nodos.getLength() == 0 && ns == null) {
            nodos = raiz.getElementsByTagName(local);
        }
        return nodos.getLength() == 0 ? null : (Element) nodos.item(0);
    }

    private static String texto(Element raiz, String ns, String local) {
        Element e = primero(raiz, ns, local);
        if (e == null) {
            return null;
        }
        String t = e.getTextContent();
        return t == null || t.isBlank() ? null : t.strip();
    }

    private static String unir(String a, String b) {
        return ((a == null ? "" : a) + (b == null ? "" : " " + b)).strip();
    }

    private static ServicioNoDisponibleException noDisponible(
        String motivo,
        Throwable causa
    ) {
        String mensaje = "PDI no disponible: " + motivo;
        return causa == null
            ? new ServicioNoDisponibleException(
                  CodigoError.PDI_NO_DISPONIBLE,
                  mensaje
              )
            : new ServicioNoDisponibleException(
                  CodigoError.PDI_NO_DISPONIBLE,
                  mensaje,
                  causa
              );
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
