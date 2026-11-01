package uy.carga.tse.logica.infraccion;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions;
import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.DERSet;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.AttributeTable;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.ess.ESSCertIDv2;
import org.bouncycastle.asn1.ess.SigningCertificateV2;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.asn1.x509.IssuerSerial;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSAttributeTableGenerationException;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.DefaultSignedAttributeTableGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Firma las actas de infraccion con PAdES B-B (ETSI EN 319 142-1): una firma
 * CMS detached (SubFilter ETSI.CAdES.detached) agregada al PDF como
 * actualizacion incremental, con el certificado del firmante referenciado en
 * el atributo signing-certificate-v2.
 * <p>
 * La clave y la cadena de certificados salen de un keystore PKCS#12. Sin
 * {@code ACTAS_FIRMA_KEYSTORE} las actas se emiten sin firma; si esta definida
 * pero no se puede usar, el despliegue falla.
 * <p>
 * Las firmas usan solo los proveedores de la JVM: BouncyCastle arma el CMS
 * pero no se registra como proveedor (no se toca la configuracion global de
 * seguridad del servidor).
 */
@Singleton
@Startup
@Lock(LockType.READ)
public class FirmaActas {

    static final String VARIABLE_KEYSTORE = "ACTAS_FIRMA_KEYSTORE";
    static final String VARIABLE_CLAVE = "ACTAS_FIRMA_CLAVE";
    static final String VARIABLE_ALIAS = "ACTAS_FIRMA_ALIAS";

    // Espacio reservado en el PDF para el CMS (firma y cadena de
    // certificados); alcanza para una cadena de varios certificados RSA 4096
    static final int TAMANO_FIRMA = 16 * 1024;

    private static final Logger log = LoggerFactory.getLogger(FirmaActas.class);

    private PrivateKey clave;
    private List<X509Certificate> cadena;
    private String algoritmo;
    private String firmante;
    private Attribute certificadoFirmante;

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        String keystore = entorno.apply(VARIABLE_KEYSTORE);
        if (keystore == null || keystore.isBlank()) {
            log.warn(
                "{} no esta definida: las actas se emiten sin firma digital",
                VARIABLE_KEYSTORE
            );
            return;
        }
        String contrasena = entorno.apply(VARIABLE_CLAVE);
        if (contrasena == null || contrasena.isEmpty()) {
            throw new IllegalStateException(
                VARIABLE_CLAVE + " no esta definida"
            );
        }
        KeyStore almacen = cargar(Path.of(keystore.trim()), contrasena);
        try {
            String alias = alias(almacen, entorno.apply(VARIABLE_ALIAS));
            if (
                !(almacen.getKey(alias, contrasena.toCharArray()) instanceof
                    PrivateKey privada)
            ) {
                // p. ej. una clave secreta: el cast daria un ClassCastException
                throw new IllegalStateException(
                    "El alias " +
                        alias +
                        " de " +
                        VARIABLE_KEYSTORE +
                        " no tiene una clave privada"
                );
            }
            clave = privada;
            cadena = cadena(almacen.getCertificateChain(alias));
            algoritmo = algoritmo(clave);
            firmante = nombreComun(cadena.getFirst());
            certificadoFirmante = certificadoFirmante(cadena.getFirst());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(
                "No se pudo leer la clave de " + VARIABLE_KEYSTORE,
                e
            );
        }
        avisarSiNoEstaVigente(cadena.getFirst());
        log.info("Las actas se firman como {}", firmante);
    }

    /** Si hay un certificado configurado para firmar. */
    public boolean habilitada() {
        return clave != null;
    }

    /**
     * El PDF con la firma agregada como actualizacion incremental (los bytes
     * originales quedan intactos al principio). Sin certificado configurado
     * devuelve el mismo PDF.
     */
    public byte[] firmar(byte[] pdf, String motivo, Instant fecha) {
        if (!habilitada()) {
            return pdf;
        }
        try (
            PDDocument documento = Loader.loadPDF(pdf);
            SignatureOptions opciones = new SignatureOptions()
        ) {
            PDSignature firma = new PDSignature();
            firma.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            firma.setSubFilter(PDSignature.SUBFILTER_ETSI_CADES_DETACHED);
            firma.setName(firmante);
            firma.setReason(motivo);
            firma.setSignDate(
                GregorianCalendar.from(fecha.atZone(InfraccionServicio.ZONA))
            );
            opciones.setPreferredSignatureSize(TAMANO_FIRMA);
            documento.addSignature(firma, this::cms, opciones);
            ByteArrayOutputStream salida = new ByteArrayOutputStream(
                pdf.length + 3 * TAMANO_FIRMA
            );
            documento.saveIncremental(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo firmar el acta", e);
        }
    }

    // Recibe los rangos del PDF que cubre la firma (todo menos el hueco
    // reservado para el CMS) y devuelve el CMS detached en DER
    private byte[] cms(InputStream contenido) throws IOException {
        try {
            CMSSignedDataGenerator generador = new CMSSignedDataGenerator();
            generador.addSignerInfoGenerator(
                new JcaSignerInfoGeneratorBuilder(
                    new JcaDigestCalculatorProviderBuilder().build()
                )
                    .setSignedAttributeGenerator(this::atributosFirmados)
                    .build(
                        new JcaContentSignerBuilder(algoritmo).build(clave),
                        cadena.getFirst()
                    )
            );
            generador.addCertificates(new JcaCertStore(cadena));
            return generador
                .generate(
                    new CMSProcessableByteArray(contenido.readAllBytes()),
                    false
                )
                .getEncoded(ASN1Encoding.DER);
        } catch (
            GeneralSecurityException
            | OperatorCreationException
            | CMSException e
        ) {
            throw new IOException("No se pudo armar la firma CMS", e);
        }
    }

    // PAdES pide signing-certificate-v2 y que la hora de firma vaya en el
    // diccionario de la firma (/M), no como atributo signing-time del CMS
    private AttributeTable atributosFirmados(Map<?, ?> parametros)
        throws CMSAttributeTableGenerationException {
        return new DefaultSignedAttributeTableGenerator(
            new AttributeTable(certificadoFirmante)
        )
            .getAttributes(parametros)
            .remove(CMSAttributes.signingTime);
    }

    private static KeyStore cargar(Path archivo, String contrasena) {
        try (InputStream entrada = Files.newInputStream(archivo)) {
            KeyStore almacen = KeyStore.getInstance("PKCS12");
            almacen.load(entrada, contrasena.toCharArray());
            return almacen;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException(
                "No se pudo abrir el keystore " +
                    archivo +
                    " (" +
                    VARIABLE_KEYSTORE +
                    "): " +
                    e.getMessage(),
                e
            );
        }
    }

    // El alias configurado o, si no hay, la unica entrada con clave privada
    private static String alias(KeyStore almacen, String configurado)
        throws GeneralSecurityException {
        if (configurado != null && !configurado.isBlank()) {
            String alias = configurado.trim();
            if (!almacen.isKeyEntry(alias)) {
                throw new IllegalStateException(
                    "El keystore no tiene una clave con el alias " + alias
                );
            }
            return alias;
        }
        List<String> conClave = new ArrayList<>();
        for (String alias : Collections.list(almacen.aliases())) {
            if (almacen.isKeyEntry(alias)) {
                conClave.add(alias);
            }
        }
        if (conClave.size() != 1) {
            throw new IllegalStateException(
                "El keystore tiene " +
                    conClave.size() +
                    " claves privadas: elegir una con " +
                    VARIABLE_ALIAS
            );
        }
        return conClave.getFirst();
    }

    private static List<X509Certificate> cadena(Certificate[] certificados) {
        if (certificados == null || certificados.length == 0) {
            throw new IllegalStateException(
                "La clave del keystore no tiene certificado"
            );
        }
        List<X509Certificate> cadena = new ArrayList<>();
        for (Certificate certificado : certificados) {
            if (!(certificado instanceof X509Certificate x509)) {
                throw new IllegalStateException(
                    "El keystore tiene un certificado que no es X.509"
                );
            }
            cadena.add(x509);
        }
        return List.copyOf(cadena);
    }

    private static String algoritmo(PrivateKey clave) {
        return switch (clave.getAlgorithm()) {
            case "RSA" -> "SHA256withRSA";
            case "EC" -> "SHA256withECDSA";
            default -> throw new IllegalStateException(
                "Tipo de clave no soportado para firmar actas: " +
                    clave.getAlgorithm()
            );
        };
    }

    // ESSCertIDv2 con el hash SHA-256 del certificado y su emisor y numero
    // de serie (RFC 5035)
    private static Attribute certificadoFirmante(X509Certificate certificado)
        throws GeneralSecurityException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(
            certificado.getEncoded()
        );
        IssuerSerial emisor = new IssuerSerial(
            X500Name.getInstance(
                certificado.getIssuerX500Principal().getEncoded()
            ),
            certificado.getSerialNumber()
        );
        return new Attribute(
            PKCSObjectIdentifiers.id_aa_signingCertificateV2,
            new DERSet(new SigningCertificateV2(new ESSCertIDv2(hash, emisor)))
        );
    }

    // El CN del titular, o el nombre completo si no tiene
    private static String nombreComun(X509Certificate certificado) {
        X500Name titular = X500Name.getInstance(
            certificado.getSubjectX500Principal().getEncoded()
        );
        RDN[] cn = titular.getRDNs(BCStyle.CN);
        if (cn.length == 0) {
            return titular.toString();
        }
        return IETFUtils.valueToString(cn[0].getFirst().getValue());
    }

    private static void avisarSiNoEstaVigente(X509Certificate certificado) {
        try {
            certificado.checkValidity();
        } catch (CertificateException e) {
            log.warn(
                "El certificado de firma de actas no esta vigente ({} a {}): " +
                    "las firmas no se van a poder validar",
                certificado.getNotBefore(),
                certificado.getNotAfter()
            );
        }
    }
}
