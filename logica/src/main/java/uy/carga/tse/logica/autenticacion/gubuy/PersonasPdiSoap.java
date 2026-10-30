package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPFaultException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongConsumer;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.XMLGregorianCalendar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.autenticacion.gubuy.pdi.ErrorServicio;
import uy.carga.tse.logica.autenticacion.gubuy.pdi.ErrorServicioFault;
import uy.carga.tse.logica.autenticacion.gubuy.pdi.PersonaType;
import uy.carga.tse.logica.autenticacion.gubuy.pdi.ServicioBasicoInformacion;
import uy.carga.tse.logica.autenticacion.gubuy.pdi.ServicioBasicoInformacionPortType;
import uy.carga.tse.logica.comun.Cedula;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/**
 * Cliente SOAP del nodo PDI (Servicio Basico de Informacion de la DNIC, R03).
 * Usa los stubs JAX-WS que genera el build desde el contrato
 * ({@code src/main/resources/wsdl/ServicioBasicoInformacion.wsdl}, copia del
 * repo sistema-pdi). Con {@code PDI_USUARIO}/{@code PDI_CLAVE} cada pedido
 * lleva un UsernameToken WS-Security ({@link EncabezadoUsernameToken}).
 * <p>
 * Resiliencia (NFR de disponibilidad): timeouts de conexion y de pedido, reintentos
 * (la consulta es de solo lectura) y circuit breaker. Que cuenta como falla:
 * <ul>
 *   <li>Fault {@code ErrorServicio} con {@code PERSONA_NO_ENCONTRADA} o {@code DOCUMENTO_INVALIDO}:
 *       la PDI respondio, la persona no existe. Devuelve vacio y no abre el breaker.</li>
 *   <li>Fault {@code ErrorServicio} con {@code NO_AUTORIZADO}: las credenciales estan mal
 *       configuradas. {@link ServicioNoDisponibleException} sin reintentar, porque el
 *       siguiente intento tambien seria rechazado.</li>
 *   <li>Cualquier otra cosa (timeout, red, 5xx sin fault de negocio, Fault de servidor, XML
 *       ilegible): {@link ServicioNoDisponibleException} con {@code PDI_NO_DISPONIBLE}.</li>
 * </ul>
 * Sin {@code PDI_URL} delega en {@link PersonasPdiSimulada}, para seguir desarrollando sin el nodo.
 */
@ApplicationScoped
@Alternative
@Priority(200)
public class PersonasPdiSoap implements PersonasPdi {

    private static final Set<String> FAULTS_DE_NEGOCIO = Set.of(
        "PERSONA_NO_ENCONTRADA",
        "DOCUMENTO_INVALIDO"
    );
    private static final String NO_AUTORIZADO = "NO_AUTORIZADO";
    private static final long PAUSA_ENTRE_INTENTOS_MS = 200;
    // Claves estandar de JAX-WS 4 para los timeouts; las lee el conduit HTTP de CXF
    private static final String TIMEOUT_CONEXION =
        "jakarta.xml.ws.client.connectionTimeout";
    private static final String TIMEOUT_RESPUESTA =
        "jakarta.xml.ws.client.receiveTimeout";

    private static final Logger log = LoggerFactory.getLogger(
        PersonasPdiSoap.class
    );

    private final PdiConfig config;
    private final PersonasPdi respaldo;
    private final ServicioBasicoInformacionPortType puerto;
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
        this.breaker = new CircuitBreaker(
            config.breakerFailureThreshold(),
            config.breakerOpenDuration(),
            clock,
            CodigoError.PDI_NO_DISPONIBLE,
            "PDI"
        );
        if (config.configurada()) {
            this.puerto = crearPuerto(config);
            log.info(
                "PDI SOAP: {}{}",
                config.url(),
                config.conCredenciales()
                    ? " (con UsernameToken de " + config.usuario() + ")"
                    : " (sin credenciales WS-Security)"
            );
        } else {
            this.puerto = null;
            log.info("PDI SOAP: sin PDI_URL, se usa la PDI simulada");
        }
    }

    /**
     * Arma el proxy una sola vez: leer el WSDL es caro. Todo se configura aca y no
     * por pedido, asi el proxy se puede compartir entre hilos.
     */
    private static ServicioBasicoInformacionPortType crearPuerto(
        PdiConfig config
    ) {
        ServicioBasicoInformacionPortType puerto =
            new ServicioBasicoInformacion().getServicioBasicoInformacionSoap();
        BindingProvider bp = (BindingProvider) puerto;
        Map<String, Object> pedido = bp.getRequestContext();
        // el soap:address del WSDL es el de desarrollo; manda PDI_URL
        pedido.put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, config.url());
        pedido.put(TIMEOUT_CONEXION, config.connectTimeout().toMillis());
        pedido.put(TIMEOUT_RESPUESTA, config.requestTimeout().toMillis());
        if (config.conCredenciales()) {
            bp.getBinding().setHandlerChain(
                List.of(
                    new EncabezadoUsernameToken(
                        config.usuario(),
                        config.clave()
                    )
                )
            );
        }
        return puerto;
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
                    e instanceof CredencialesRechazadas ||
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
        PersonaType persona;
        try {
            persona = puerto.obtenerPersona(documento);
        } catch (ErrorServicioFault e) {
            return interpretarFault(e.getFaultInfo());
        } catch (SOAPFaultException e) {
            String origen =
                e.getFault() == null
                    ? "?"
                    : e.getFault().getFaultCodeAsQName().getLocalPart();
            throw noDisponible("Fault " + origen, e);
        } catch (WebServiceException e) {
            // timeout, red, HTTP sin SOAP, XML ilegible: CXF lo envuelve todo aca
            Throwable causa = e.getCause() == null ? e : e.getCause();
            throw noDisponible(
                "sin respuesta valida (" +
                    causa.getClass().getSimpleName() +
                    ")",
                e
            );
        }
        if (persona == null) {
            throw noDisponible("respuesta sin Persona", null);
        }
        return Optional.of(interpretarPersona(persona));
    }

    private Optional<DatosPersona> interpretarFault(ErrorServicio detalle) {
        String codigo = detalle == null ? null : detalle.getCodigo();
        if (codigo != null && FAULTS_DE_NEGOCIO.contains(codigo)) {
            log.info("PDI SOAP: la persona no esta ({})", codigo);
            return Optional.empty();
        }
        if (NO_AUTORIZADO.equals(codigo)) {
            log.error(
                "PDI SOAP: la PDI rechazo las credenciales WS-Security; " +
                    "revisar PDI_USUARIO y PDI_CLAVE"
            );
            throw new CredencialesRechazadas();
        }
        throw noDisponible(
            "Fault ErrorServicio" + (codigo == null ? "" : " " + codigo),
            null
        );
    }

    private static DatosPersona interpretarPersona(PersonaType persona) {
        String nombre = unir(
            persona.getPrimerNombre(),
            persona.getSegundoNombre()
        );
        String apellido = unir(
            persona.getPrimerApellido(),
            persona.getSegundoApellido()
        );
        LocalDate fecha = fecha(persona.getFechaNacimiento());
        if (nombre.isEmpty() || apellido.isEmpty() || fecha == null) {
            throw noDisponible("respuesta incompleta", null);
        }
        return new DatosPersona(nombre, apellido, fecha);
    }

    /** xsd:date admite zona (1990-05-17Z o -03:00): se usa solo la fecha. */
    private static LocalDate fecha(XMLGregorianCalendar xml) {
        if (
            xml == null ||
            xml.getYear() == DatatypeConstants.FIELD_UNDEFINED ||
            xml.getMonth() == DatatypeConstants.FIELD_UNDEFINED ||
            xml.getDay() == DatatypeConstants.FIELD_UNDEFINED
        ) {
            return null;
        }
        try {
            return LocalDate.of(xml.getYear(), xml.getMonth(), xml.getDay());
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static String unir(String a, String b) {
        return (
            (a == null ? "" : a.strip()) +
            (b == null || b.isBlank() ? "" : " " + b.strip())
        ).strip();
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

    /** La PDI rechazo el UsernameToken: no se reintenta. */
    private static final class CredencialesRechazadas
        extends ServicioNoDisponibleException
    {

        CredencialesRechazadas() {
            super(
                CodigoError.PDI_NO_DISPONIBLE,
                "PDI no disponible: credenciales WS-Security rechazadas"
            );
        }
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
