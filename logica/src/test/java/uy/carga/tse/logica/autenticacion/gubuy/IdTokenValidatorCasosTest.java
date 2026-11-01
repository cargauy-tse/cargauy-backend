package uy.carga.tse.logica.autenticacion.gubuy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.CLIENT_ID;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.CLOCK;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.ISSUER;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.NOW;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.config;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.idToken;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.jwks;
import static uy.carga.tse.logica.autenticacion.gubuy.TestSupport.rsaKeys;

import io.jsonwebtoken.Jwts;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.logica.autenticacion.gubuy.IdTokenValidatorTest.FakeClient;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

/** Casos de IdTokenValidator que no cubre IdTokenValidatorTest. */
class IdTokenValidatorCasosTest {

    private static String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String b64(String texto) {
        return b64(texto.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64(BigInteger valor) {
        byte[] bytes = valor.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return b64(bytes);
    }

    private static JsonObject jwk(
        String kid,
        String kty,
        String use,
        KeyPair keys
    ) {
        RSAPublicKey pub = (RSAPublicKey) keys.getPublic();
        JsonObjectBuilder jwk = Json.createObjectBuilder()
            .add("kty", kty)
            .add("n", b64(pub.getModulus()))
            .add("e", b64(pub.getPublicExponent()));
        if (kid != null) {
            jwk.add("kid", kid);
        }
        if (use != null) {
            jwk.add("use", use);
        }
        return jwk.build();
    }

    private static String jwksDe(JsonObject... claves) {
        var lista = Json.createArrayBuilder();
        for (JsonObject clave : claves) {
            lista.add(clave);
        }
        return Json.createObjectBuilder().add("keys", lista).build().toString();
    }

    @Nested
    class ConLaLibreria {

        private KeyPair keys;
        private FakeClient client;
        private IdTokenValidator validator;

        @BeforeEach
        void preparar() {
            keys = rsaKeys();
            client = new FakeClient();
            client.jwks = jwks(keys, "k1");
            validator = new IdTokenValidator(config(false), client, CLOCK);
        }

        @Test
        void aceptaLaCedulaComoNumero() {
            String token = idToken(
                keys,
                "k1",
                Map.of("numero_documento", 12345678L)
            );

            assertEquals(
                "12345678",
                validator.validate(token, "nonce-1").documento()
            );
        }

        @Test
        void sinClaimDeNivelConfiguradoElNivelEsNull() {
            GubUyConfig base = config(false);
            GubUyConfig sinNivel = new GubUyConfig(
                base.issuer(),
                base.clientId(),
                base.clientSecret(),
                base.redirectUri(),
                base.scopes(),
                base.allowedReturnPrefixes(),
                base.flowKey(),
                base.usePkce(),
                base.documentClaim(),
                null,
                base.connectTimeout(),
                base.requestTimeout(),
                base.breakerFailureThreshold(),
                base.breakerOpenDuration(),
                base.flowTtl(),
                base.cookieSecure()
            );
            var conConfig = new IdTokenValidator(sinNivel, client, CLOCK);

            assertNull(
                conConfig
                    .validate(idToken(keys, "k1", Map.of()), "nonce-1")
                    .nivel()
            );
        }

        @Test
        void aceptaUnTokenRecienVencidoDentroDelMargenDeReloj() {
            String token = idToken(
                keys,
                "k1",
                Map.of("exp", Date.from(NOW.minusSeconds(30)))
            );

            assertEquals(
                "12345678",
                validator.validate(token, "nonce-1").documento()
            );
        }

        @Test
        void rechazaUnTokenQueTodaviaNoEsValido() {
            String token = idToken(
                keys,
                "k1",
                Map.of("nbf", NOW.plusSeconds(3600).getEpochSecond())
            );

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, "nonce-1")
            );
        }

        @Test
        void rechazaSiNoHayNonceEsperado() {
            String token = idToken(keys, "k1", Map.of());

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, null)
            );
        }

        @Test
        void rechazaUnTokenSinNonce() {
            Map<String, Object> sinNonce = new HashMap<>();
            sinNonce.put("nonce", null);
            String token = idToken(keys, "k1", sinNonce);

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, "nonce-1")
            );
        }

        @Test
        void rechazaUnTokenHmacConElKidDeUnaClaveRsa() {
            // Confusion de algoritmo: HS256 con una clave cualquiera y el kid
            // de la clave publica de gub.uy
            SecretKey secreto = Jwts.SIG.HS256.key().build();
            String token = Jwts.builder()
                .header()
                .keyId("k1")
                .and()
                .issuer(ISSUER)
                .audience()
                .add(CLIENT_ID)
                .and()
                .expiration(Date.from(NOW.plusSeconds(300)))
                .claim("nonce", "nonce-1")
                .claim("numero_documento", "12345678")
                .signWith(secreto)
                .compact();

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, "nonce-1")
            );
        }

        @Test
        void aceptaUnaAudienciaConVariosClientes() {
            String token = Jwts.builder()
                .header()
                .keyId("k1")
                .and()
                .issuer(ISSUER)
                .subject("uid-123")
                .audience()
                .add("otro-cliente")
                .add(CLIENT_ID)
                .and()
                .expiration(Date.from(NOW.plusSeconds(300)))
                .claim("nonce", "nonce-1")
                .claim("numero_documento", "12345678")
                .signWith(keys.getPrivate(), Jwts.SIG.RS256)
                .compact();

            assertEquals(
                "12345678",
                validator.validate(token, "nonce-1").documento()
            );
        }

        @Test
        void unTokenSinKidSeRechazaSinDescargarElJwks() {
            String token = Jwts.builder()
                .issuer(ISSUER)
                .audience()
                .add(CLIENT_ID)
                .and()
                .expiration(Date.from(NOW.plusSeconds(300)))
                .claim("nonce", "nonce-1")
                .signWith(keys.getPrivate(), Jwts.SIG.RS256)
                .compact();

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, "nonce-1")
            );
            assertEquals(0, client.jwksFetches);
        }

        @Test
        void delJwksUsaSoloClavesRsaDeFirmaConKid() {
            KeyPair otra = rsaKeys();
            client.jwks = jwksDe(
                jwk("k1", "RSA", "enc", otra),
                jwk(null, "RSA", "sig", otra),
                jwk("k1", "EC", "sig", otra),
                Json.createObjectBuilder()
                    .add("kty", "RSA")
                    .add("kid", "roto")
                    .add("n", "%%%")
                    .add("e", "AQAB")
                    .build(),
                jwk("k1", "RSA", null, keys)
            );

            assertEquals(
                "12345678",
                validator
                    .validate(idToken(keys, "k1", Map.of()), "nonce-1")
                    .documento()
            );
        }

        @Test
        void unaClaveDeCifradoNoSirveParaFirmar() {
            client.jwks = jwksDe(jwk("k1", "RSA", "enc", keys));

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(idToken(keys, "k1", Map.of()), "nonce-1")
            );
        }

        @Test
        void unJwksQueNoEsJsonEsUnProblemaDeDisponibilidad() {
            client.jwks = "<html>mantenimiento</html>";

            ServicioNoDisponibleException e = assertThrows(
                ServicioNoDisponibleException.class,
                () ->
                    validator.validate(idToken(keys, "k1", Map.of()), "nonce-1")
            );
            assertEquals(CodigoError.GUBUY_NO_DISPONIBLE, e.codigo());
        }

        @Test
        void unJwksSinClavesRechazaElToken() {
            client.jwks = "{}";

            assertThrows(GubUyAuthException.class, () ->
                validator.validate(idToken(keys, "k1", Map.of()), "nonce-1")
            );
        }
    }

    /** GUBUY_ALLOW_WEAK_RSA=true: la firma se verifica a mano. */
    @Nested
    class ConClaveDebil {

        private KeyPair debil;
        private FakeClient client;
        private IdTokenValidator validator;

        @BeforeEach
        void preparar() throws Exception {
            KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
            generador.initialize(1024);
            debil = generador.generateKeyPair();
            client = new FakeClient();
            client.jwks = jwks(debil, "k1");
            validator = new IdTokenValidator(
                config(false),
                client,
                CLOCK,
                true
            );
        }

        private JsonObjectBuilder payload() {
            return Json.createObjectBuilder()
                .add("iss", ISSUER)
                .add("sub", "uid-123")
                .add("aud", CLIENT_ID)
                .add("exp", NOW.plusSeconds(300).getEpochSecond())
                .add("nonce", "nonce-1")
                .add("numero_documento", "1.234.567-8")
                .add("email", "chofer@example.uy")
                .add("nid", 2);
        }

        private String token(Consumer<JsonObjectBuilder> cambios) {
            return token("{\"alg\":\"RS256\",\"kid\":\"k1\"}", cambios);
        }

        private String token(
            String header,
            Consumer<JsonObjectBuilder> cambios
        ) {
            JsonObjectBuilder cuerpo = payload();
            cambios.accept(cuerpo);
            String firmado = b64(header) + "." + b64(cuerpo.build().toString());
            return firmado + "." + firmar(firmado);
        }

        private String firmar(String contenido) {
            try {
                Signature firma = Signature.getInstance("SHA256withRSA");
                firma.initSign(debil.getPrivate());
                firma.update(contenido.getBytes(StandardCharsets.US_ASCII));
                return b64(firma.sign());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        private void rechaza(String token) {
            GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
                validator.validate(token, "nonce-1")
            );
            assertEquals(CodigoError.GUBUY_TOKEN_INVALIDO, e.codigo());
        }

        @Test
        void aceptaUnTokenFirmadoConUnaClaveDe1024Bits() {
            var identidad = validator.validate(token(c -> {}), "nonce-1");

            assertEquals("uid-123", identidad.subject());
            assertEquals("12345678", identidad.documento());
            assertEquals("chofer@example.uy", identidad.email());
            assertEquals("2", identidad.nivel());
        }

        @Test
        void aceptaUnaAudienciaEnLista() {
            String token = token(c ->
                c.add(
                    "aud",
                    Json.createArrayBuilder().add("otro").add(CLIENT_ID)
                )
            );

            assertEquals(
                "12345678",
                validator.validate(token, "nonce-1").documento()
            );
        }

        @Test
        void rechazaUnaFirmaAlterada() {
            String[] partes = token(c -> {}).split("\\.");
            String otroPayload = b64(
                payload().add("numero_documento", "99999999").build().toString()
            );

            rechaza(partes[0] + "." + otroPayload + "." + partes[2]);
        }

        @Test
        void rechazaAlgoritmosQueNoSonRs256() {
            rechaza(token("{\"alg\":\"none\",\"kid\":\"k1\"}", c -> {}));
            rechaza(token("{\"alg\":\"HS256\",\"kid\":\"k1\"}", c -> {}));
            rechaza(token("{\"kid\":\"k1\"}", c -> {}));
        }

        @Test
        void rechazaElEmisorOLaAudienciaDeOtro() {
            rechaza(token(c -> c.add("iss", "https://evil.example")));
            rechaza(token(c -> c.add("aud", "otro-cliente")));
            rechaza(
                token(c -> c.add("aud", Json.createArrayBuilder().add("otro")))
            );
            rechaza(token(c -> c.remove("aud")));
        }

        @Test
        void rechazaUnTokenVencidoOSinVencimiento() {
            rechaza(
                token(c ->
                    c.add("exp", NOW.minusSeconds(3600).getEpochSecond())
                )
            );
            rechaza(token(c -> c.remove("exp")));
            rechaza(token(c -> c.add("exp", "manana")));
        }

        @Test
        void respetaElMargenDeRelojEnExpYNbf() {
            String recienVencido = token(c ->
                c.add("exp", NOW.minusSeconds(30).getEpochSecond())
            );
            String casiValido = token(c ->
                c.add("nbf", NOW.plusSeconds(30).getEpochSecond())
            );

            assertEquals(
                "12345678",
                validator.validate(recienVencido, "nonce-1").documento()
            );
            assertEquals(
                "12345678",
                validator.validate(casiValido, "nonce-1").documento()
            );
            rechaza(
                token(c -> c.add("nbf", NOW.plusSeconds(3600).getEpochSecond()))
            );
        }

        @Test
        void rechazaElNonceDistinto() {
            String token = token(c -> c.add("nonce", "otro"));

            rechaza(token);
        }

        @Test
        void rechazaUnTokenQueNoTieneTresPartes() {
            rechaza("solo.dos");
            rechaza("a.b.c.d");
        }

        @Test
        void rechazaUnEncabezadoQueNoEsJson() {
            rechaza(b64("no es json") + ".e30.firma");
        }

        @Test
        void rechazaUnEncabezadoQueNoEsBase64() {
            // Se lee antes de verificar la firma: tiene que ser un token
            // invalido (el callback vuelve al front con el error), no una
            // excepcion inesperada
            rechaza("%%%.e30.firma");
        }

        @Test
        void rechazaUnaFirmaQueNoEsBase64() {
            String[] partes = token(c -> {}).split("\\.");

            rechaza(partes[0] + "." + partes[1] + ".%%%");
        }

        @Test
        void rechazaUnKidDesconocido() {
            rechaza(token("{\"alg\":\"RS256\",\"kid\":\"otro\"}", c -> {}));
        }
    }
}
