package uy.carga.tse.logica.autenticacion.gubuy;

import jakarta.xml.soap.SOAPElement;
import jakarta.xml.soap.SOAPEnvelope;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPHeader;
import jakarta.xml.soap.SOAPHeaderElement;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPHandler;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import java.util.Objects;
import java.util.Set;
import javax.xml.namespace.QName;

/**
 * Handler JAX-WS que agrega a cada pedido saliente el encabezado WS-Security
 * 1.0 con un {@code wsse:UsernameToken} de tipo PasswordText (UsernameToken
 * Profile 1.0). La clave va en claro dentro del mensaje: solo es seguro sobre
 * https, por eso {@link PdiConfig} rechaza credenciales con una URL http.
 * <p>
 * Usa solo las APIs estandar (JAX-WS y SAAJ), no las de CXF: no hace falta
 * importar modulos de WildFly en el despliegue. SAAJ escapa el texto, asi que
 * una clave con {@code <} o {@code &} no rompe el XML.
 */
final class EncabezadoUsernameToken implements SOAPHandler<SOAPMessageContext> {

    static final String WSSE =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";
    static final String PASSWORD_TEXT =
        "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText";

    private final String usuario;
    private final String clave;

    EncabezadoUsernameToken(String usuario, String clave) {
        this.usuario = Objects.requireNonNull(usuario, "usuario");
        this.clave = Objects.requireNonNull(clave, "clave");
    }

    @Override
    public boolean handleMessage(SOAPMessageContext contexto) {
        if (
            !Boolean.TRUE.equals(
                contexto.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)
            )
        ) {
            return true;
        }
        try {
            SOAPEnvelope sobre = contexto
                .getMessage()
                .getSOAPPart()
                .getEnvelope();
            SOAPHeader encabezado =
                sobre.getHeader() != null
                    ? sobre.getHeader()
                    : sobre.addHeader();
            SOAPHeaderElement seguridad = encabezado.addHeaderElement(
                new QName(WSSE, "Security", "wsse")
            );
            seguridad.setMustUnderstand(true);
            SOAPElement token = seguridad.addChildElement(
                "UsernameToken",
                "wsse"
            );
            token.addChildElement("Username", "wsse").addTextNode(usuario);
            SOAPElement password = token.addChildElement("Password", "wsse");
            password.setAttribute("Type", PASSWORD_TEXT);
            password.addTextNode(clave);
        } catch (SOAPException e) {
            throw new WebServiceException(
                "No se pudo armar el encabezado WS-Security",
                e
            );
        }
        return true;
    }

    /** Ningun encabezado de las respuestas es para este handler. */
    @Override
    public Set<QName> getHeaders() {
        return Set.of();
    }

    @Override
    public boolean handleFault(SOAPMessageContext contexto) {
        return true;
    }

    @Override
    public void close(MessageContext contexto) {}
}
