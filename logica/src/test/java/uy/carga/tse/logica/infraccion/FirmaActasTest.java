package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.ess.SigningCertificateV2;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignerDigestMismatchException;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FirmaActasTest {

    private static final String CONTRASENA = "clave-de-prueba";
    private static final String NOMBRE = "CargaUY Actas";
    private static final Instant AHORA = Instant.parse("2026-10-12T15:00:00Z");
    private static final String MOTIVO = "Acta de infracción Nº 1234ABCD";

    @TempDir
    static Path directorio;

    private static KeyPair claves;
    private static Path keystore;
    private static X509Certificate certificado;
    private static byte[] pdf;

    @BeforeAll
    static void preparar() throws Exception {
        KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
        generador.initialize(2048);
        claves = generador.generateKeyPair();
        certificado = autofirmado(claves);
        keystore = guardar(
            "actas.p12",
            Map.of("actas", new Entrada(claves, certificado))
        );
        pdf = pdfVacio();
    }

    @Test
    void sinKeystoreDevuelveElPdfSinFirmar() {
        FirmaActas firma = new FirmaActas();
        firma.iniciar(new HashMap<String, String>()::get);

        assertFalse(firma.habilitada());
        assertSame(pdf, firma.firmar(pdf, MOTIVO, AHORA));
    }

    @Test
    void agregaLaFirmaSinTocarLosBytesOriginales() throws Exception {
        byte[] firmado = firma(entorno()).firmar(pdf, MOTIVO, AHORA);

        assertArrayEquals(pdf, Arrays.copyOf(firmado, pdf.length));
        try (PDDocument documento = Loader.loadPDF(firmado)) {
            List<PDSignature> firmas = documento.getSignatureDictionaries();
            assertEquals(1, firmas.size());
            PDSignature firma = firmas.getFirst();
            assertEquals(
                PDSignature.FILTER_ADOBE_PPKLITE.getName(),
                firma.getFilter()
            );
            assertEquals(
                PDSignature.SUBFILTER_ETSI_CADES_DETACHED.getName(),
                firma.getSubFilter()
            );
            assertEquals(NOMBRE, firma.getName());
            assertEquals(MOTIVO, firma.getReason());
            assertEquals(AHORA, firma.getSignDate().toInstant());
            // La firma cubre todo el archivo salvo el hueco del CMS
            int[] rango = firma.getByteRange();
            assertEquals(0, rango[0]);
            assertEquals(firmado.length, rango[2] + rango[3]);
        }
    }

    @Test
    void laFirmaEsValidaYCumplePades() throws Exception {
        byte[] firmado = firma(entorno()).firmar(pdf, MOTIVO, AHORA);

        SignerInformation firmante = firmante(firmado);
        assertTrue(
            firmante.verify(
                new JcaSimpleSignerInfoVerifierBuilder().build(certificado)
            )
        );
        // PAdES B-B: signing-certificate-v2 con el hash del certificado y sin
        // signing-time (la hora va en /M)
        Attribute atributo = firmante
            .getSignedAttributes()
            .get(PKCSObjectIdentifiers.id_aa_signingCertificateV2);
        assertNotNull(atributo);
        SigningCertificateV2 referencia = SigningCertificateV2.getInstance(
            atributo.getAttrValues().getObjectAt(0)
        );
        assertArrayEquals(
            MessageDigest.getInstance("SHA-256").digest(
                certificado.getEncoded()
            ),
            referencia.getCerts()[0].getCertHash()
        );
        assertNull(
            firmante.getSignedAttributes().get(CMSAttributes.signingTime)
        );
    }

    @Test
    void unPdfAlteradoNoPasaLaVerificacion() throws Exception {
        byte[] firmado = firma(entorno()).firmar(pdf, MOTIVO, AHORA);
        // Cambia un byte del contenido original, cubierto por la firma
        firmado[pdf.length / 2] ^= 1;

        SignerInformation firmante = firmante(firmado);
        assertThrows(CMSSignerDigestMismatchException.class, () ->
            firmante.verify(
                new JcaSimpleSignerInfoVerifierBuilder().build(certificado)
            )
        );
    }

    @Test
    void usaElAliasConfiguradoSiHayVariasClaves() throws Exception {
        KeyPairGenerator generador = KeyPairGenerator.getInstance("EC");
        generador.initialize(256);
        KeyPair otras = generador.generateKeyPair();
        X509Certificate otro = autofirmado(otras);
        Path varias = guardar(
            "varias.p12",
            Map.of(
                "actas",
                new Entrada(claves, certificado),
                "otra",
                new Entrada(otras, otro)
            )
        );
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_KEYSTORE, varias.toString());

        assertFallaAlIniciar(entorno);

        entorno.put(FirmaActas.VARIABLE_ALIAS, "otra");
        byte[] firmado = firma(entorno).firmar(pdf, MOTIVO, AHORA);
        assertTrue(
            firmante(firmado).verify(
                new JcaSimpleSignerInfoVerifierBuilder().build(otro)
            )
        );
    }

    @Test
    void iniciarFallaSinContrasena() {
        Map<String, String> entorno = entorno();
        entorno.remove(FirmaActas.VARIABLE_CLAVE);

        assertFallaAlIniciar(entorno);
    }

    @Test
    void iniciarFallaConContrasenaIncorrecta() {
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_CLAVE, "otra-clave");

        assertFallaAlIniciar(entorno);
    }

    @Test
    void iniciarFallaSiNoExisteElKeystore() {
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            directorio.resolve("no-existe.p12").toString()
        );

        assertFallaAlIniciar(entorno);
    }

    @Test
    void iniciarFallaConUnAliasInexistente() {
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_ALIAS, "no-existe");

        assertFallaAlIniciar(entorno);
    }

    @Test
    void sinVariablesDeEntornoNoFirma() {
        assumeTrue(System.getenv(FirmaActas.VARIABLE_KEYSTORE) == null);
        FirmaActas firma = new FirmaActas();

        firma.iniciar();

        assertFalse(firma.habilitada());
    }

    @Test
    void unKeystoreEnBlancoEsComoNoTenerlo() {
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_KEYSTORE, "   ");
        FirmaActas firma = new FirmaActas();

        firma.iniciar(entorno::get);

        assertFalse(firma.habilitada());
        assertSame(pdf, firma.firmar(pdf, MOTIVO, AHORA));
    }

    @Test
    void iniciarFallaConContrasenaVacia() {
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_CLAVE, "");

        assertFallaAlIniciar(entorno);
    }

    @Test
    void unAliasEnBlancoEligeLaUnicaClave() throws Exception {
        Map<String, String> entorno = entorno();
        entorno.put(FirmaActas.VARIABLE_ALIAS, "  ");

        byte[] firmado = firma(entorno).firmar(pdf, MOTIVO, AHORA);

        assertTrue(
            firmante(firmado).verify(
                new JcaSimpleSignerInfoVerifierBuilder().build(certificado)
            )
        );
    }

    @Test
    void iniciarFallaSiElKeystoreNoTieneClaves() throws Exception {
        KeyStore almacen = KeyStore.getInstance("PKCS12");
        almacen.load(null, null);
        almacen.setCertificateEntry("confianza", certificado);
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            escribir("sin-claves.p12", almacen).toString()
        );

        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () -> new FirmaActas().iniciar(entorno::get)
        );
        assertTrue(e.getMessage().contains("0 claves privadas"));
    }

    @Test
    void iniciarFallaSiLaClaveTieneOtraContrasena() throws Exception {
        KeyStore almacen = KeyStore.getInstance("PKCS12");
        almacen.load(null, null);
        almacen.setKeyEntry(
            "actas",
            claves.getPrivate(),
            "otra-clave".toCharArray(),
            new Certificate[] { certificado }
        );
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            escribir("otra-clave.p12", almacen).toString()
        );

        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () -> new FirmaActas().iniciar(entorno::get)
        );
        assertTrue(e.getMessage().contains("No se pudo leer la clave"));
    }

    @Test
    void iniciarFallaSiElAliasTieneUnaClaveSecreta() throws Exception {
        KeyStore almacen = KeyStore.getInstance("PKCS12");
        almacen.load(null, null);
        almacen.setEntry(
            "secreta",
            new KeyStore.SecretKeyEntry(new SecretKeySpec(new byte[32], "AES")),
            new KeyStore.PasswordProtection(CONTRASENA.toCharArray())
        );
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            escribir("clave-secreta.p12", almacen).toString()
        );
        entorno.put(FirmaActas.VARIABLE_ALIAS, "secreta");

        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () -> new FirmaActas().iniciar(entorno::get)
        );
        assertTrue(e.getMessage().contains("no tiene una clave privada"));
    }

    @Test
    void iniciarFallaConUnTipoDeClaveNoSoportado() throws Exception {
        KeyPair ed = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        X509Certificate cert = certificado(
            ed,
            "CN=" + NOMBRE,
            Instant.now().minus(Duration.ofDays(1)),
            Instant.now().plus(Duration.ofDays(1)),
            "Ed25519"
        );
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            guardar(
                "ed25519.p12",
                Map.of("actas", new Entrada(ed, cert))
            ).toString()
        );

        IllegalStateException e = assertThrows(
            IllegalStateException.class,
            () -> new FirmaActas().iniciar(entorno::get)
        );
        assertTrue(e.getMessage().contains("no soportado"));
    }

    @Test
    void sinCnElFirmanteEsElNombreCompletoDelTitular() throws Exception {
        X509Certificate sinCn = certificado(
            claves,
            "O=CargaUY, C=UY",
            Instant.now().minus(Duration.ofDays(1)),
            Instant.now().plus(Duration.ofDays(1)),
            "SHA256withRSA"
        );
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            guardar(
                "sin-cn.p12",
                Map.of("actas", new Entrada(claves, sinCn))
            ).toString()
        );

        byte[] firmado = firma(entorno).firmar(pdf, MOTIVO, AHORA);

        try (PDDocument documento = Loader.loadPDF(firmado)) {
            String nombre = documento
                .getSignatureDictionaries()
                .getFirst()
                .getName();
            assertTrue(nombre.contains("O=CargaUY"), nombre);
            assertTrue(nombre.contains("C=UY"), nombre);
        }
    }

    @Test
    void unCertificadoVencidoIgualHabilitaLaFirma() throws Exception {
        X509Certificate vencido = certificado(
            claves,
            "CN=" + NOMBRE,
            Instant.now().minus(Duration.ofDays(60)),
            Instant.now().minus(Duration.ofDays(30)),
            "SHA256withRSA"
        );
        Map<String, String> entorno = entorno();
        entorno.put(
            FirmaActas.VARIABLE_KEYSTORE,
            guardar(
                "vencido.p12",
                Map.of("actas", new Entrada(claves, vencido))
            ).toString()
        );

        byte[] firmado = firma(entorno).firmar(pdf, MOTIVO, AHORA);

        assertTrue(firmado.length > pdf.length);
    }

    @Test
    void firmarAlgoQueNoEsUnPdfFallaConUncheckedIOException() {
        FirmaActas firma = firma(entorno());

        assertThrows(UncheckedIOException.class, () ->
            firma.firmar(
                "no es un pdf".getBytes(StandardCharsets.UTF_8),
                MOTIVO,
                AHORA
            )
        );
    }

    private static Path escribir(String nombre, KeyStore almacen)
        throws Exception {
        Path archivo = directorio.resolve(nombre);
        try (OutputStream salida = Files.newOutputStream(archivo)) {
            almacen.store(salida, CONTRASENA.toCharArray());
        }
        return archivo;
    }

    private static X509Certificate certificado(
        KeyPair claves,
        String titular,
        Instant desde,
        Instant hasta,
        String algoritmo
    ) throws Exception {
        X500Name nombre = new X500Name(titular);
        return new JcaX509CertificateConverter().getCertificate(
            new JcaX509v3CertificateBuilder(
                nombre,
                BigInteger.valueOf(desde.toEpochMilli()),
                Date.from(desde),
                Date.from(hasta),
                nombre,
                claves.getPublic()
            ).build(
                new JcaContentSignerBuilder(algoritmo).build(
                    claves.getPrivate()
                )
            )
        );
    }

    private static Map<String, String> entorno() {
        Map<String, String> entorno = new HashMap<>();
        entorno.put(FirmaActas.VARIABLE_KEYSTORE, keystore.toString());
        entorno.put(FirmaActas.VARIABLE_CLAVE, CONTRASENA);
        return entorno;
    }

    private static FirmaActas firma(Map<String, String> entorno) {
        FirmaActas firma = new FirmaActas();
        firma.iniciar(entorno::get);
        assertTrue(firma.habilitada());
        return firma;
    }

    private static void assertFallaAlIniciar(Map<String, String> entorno) {
        assertThrows(IllegalStateException.class, () ->
            new FirmaActas().iniciar(entorno::get)
        );
    }

    // El CMS del PDF firmado, con el contenido que cubre la firma
    private static SignerInformation firmante(byte[] firmado) throws Exception {
        try (PDDocument documento = Loader.loadPDF(firmado)) {
            PDSignature firma = documento.getSignatureDictionaries().getFirst();
            // El hueco reservado viene relleno con ceros despues del CMS: se
            // lee solo el primer objeto, como hacen los validadores
            ContentInfo contenido;
            try (
                ASN1InputStream entrada = new ASN1InputStream(
                    firma.getContents()
                )
            ) {
                contenido = ContentInfo.getInstance(entrada.readObject());
            }
            CMSSignedData cms = new CMSSignedData(
                new CMSProcessableByteArray(firma.getSignedContent(firmado)),
                contenido
            );
            return cms.getSignerInfos().getSigners().iterator().next();
        }
    }

    private record Entrada(KeyPair claves, X509Certificate certificado) {}

    private static Path guardar(String nombre, Map<String, Entrada> entradas)
        throws Exception {
        KeyStore almacen = KeyStore.getInstance("PKCS12");
        almacen.load(null, null);
        for (Map.Entry<String, Entrada> entrada : entradas.entrySet()) {
            almacen.setKeyEntry(
                entrada.getKey(),
                entrada.getValue().claves().getPrivate(),
                CONTRASENA.toCharArray(),
                new Certificate[] { entrada.getValue().certificado() }
            );
        }
        Path archivo = directorio.resolve(nombre);
        try (OutputStream salida = Files.newOutputStream(archivo)) {
            almacen.store(salida, CONTRASENA.toCharArray());
        }
        return archivo;
    }

    private static X509Certificate autofirmado(KeyPair claves)
        throws Exception {
        X500Name nombre = new X500Name("CN=" + NOMBRE + ", O=CargaUY, C=UY");
        Instant desde = Instant.now().minus(Duration.ofDays(1));
        String algoritmo = claves.getPrivate().getAlgorithm().equals("EC")
            ? "SHA256withECDSA"
            : "SHA256withRSA";
        return new JcaX509CertificateConverter().getCertificate(
            new JcaX509v3CertificateBuilder(
                nombre,
                BigInteger.valueOf(desde.toEpochMilli()),
                Date.from(desde),
                Date.from(desde.plus(Duration.ofDays(30))),
                nombre,
                claves.getPublic()
            ).build(
                new JcaContentSignerBuilder(algoritmo).build(
                    claves.getPrivate()
                )
            )
        );
    }

    private static byte[] pdfVacio() throws IOException {
        try (PDDocument documento = new PDDocument()) {
            documento.addPage(new PDPage());
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            documento.save(salida);
            return salida.toByteArray();
        }
    }
}
