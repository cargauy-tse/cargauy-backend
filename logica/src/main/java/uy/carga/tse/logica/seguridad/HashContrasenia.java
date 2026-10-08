package uy.carga.tse.logica.seguridad;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

@ApplicationScoped
public class HashContrasenia {

    private static final String ALGORITMO = "PBKDF2WithHmacSHA256";
    private static final int ITERACIONES = 210_000;
    private static final int BYTES_SALT = 32;
    private static final int BITS_CLAVE = 256;

    private final SecureRandom azar = new SecureRandom();

    private String hashFicticio;

    @PostConstruct
    void iniciar() {
        hashFicticio = hashear(UUID.randomUUID().toString().toCharArray());
    }

    public String hashear(char[] contrasenia) {
        byte[] salt = new byte[BYTES_SALT];
        azar.nextBytes(salt);
        byte[] hash = derivar(contrasenia, salt, ITERACIONES);
        Base64.Encoder base64 = Base64.getEncoder();
        return (
            ALGORITMO +
            ":" +
            ITERACIONES +
            ":" +
            base64.encodeToString(salt) +
            ":" +
            base64.encodeToString(hash)
        );
    }

    public boolean verificar(char[] contrasenia, String hashAlmacenado) {
        if (hashAlmacenado == null) {
            comparar(contrasenia, hashFicticio);
            return false;
        }
        return comparar(contrasenia, hashAlmacenado);
    }

    private boolean comparar(char[] contrasenia, String almacenado) {
        String[] partes = almacenado.split(":");
        if (partes.length != 4 || !ALGORITMO.equals(partes[0])) {
            return false;
        }
        try {
            int iteraciones = Integer.parseInt(partes[1]);
            Base64.Decoder base64 = Base64.getDecoder();
            byte[] salt = base64.decode(partes[2]);
            byte[] esperado = base64.decode(partes[3]);
            byte[] calculado = derivar(contrasenia, salt, iteraciones);
            return MessageDigest.isEqual(esperado, calculado);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derivar(
        char[] contrasenia,
        byte[] salt,
        int iteraciones
    ) {
        PBEKeySpec spec = new PBEKeySpec(
            contrasenia,
            salt,
            iteraciones,
            BITS_CLAVE
        );
        try {
            return SecretKeyFactory.getInstance(ALGORITMO)
                .generateSecret(spec)
                .getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 no disponible", e);
        } finally {
            spec.clearPassword();
        }
    }
}
