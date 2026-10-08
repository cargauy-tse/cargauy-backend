package uy.carga.tse.logica.seguridad;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import uy.carga.tse.entidades.enums.RolInterno;

@Singleton
@Startup
@Lock(LockType.READ)
public class EmisorJwt {

    static final int LARGO_MINIMO_SECRETO = 32;
    static final String EMISOR = "cargauy";
    private static final long VIGENCIA_POR_DEFECTO_MINUTOS = 480;

    private SecretKey clave;
    private Duration vigencia;

    @PostConstruct
    void iniciar() {
        String secreto = System.getenv("JWT_SECRET");
        if (secreto == null || secreto.length() < LARGO_MINIMO_SECRETO) {
            throw new IllegalStateException(
                "JWT_SECRET no esta definida o tiene menos de " +
                    LARGO_MINIMO_SECRETO +
                    " caracteres"
            );
        }
        clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));

        long minutos = VIGENCIA_POR_DEFECTO_MINUTOS;
        String configurada = System.getenv("JWT_EXPIRACION_MINUTOS");
        if (configurada != null && !configurada.isBlank()) {
            try {
                minutos = Long.parseLong(configurada.trim());
            } catch (NumberFormatException e) {
                throw new IllegalStateException(
                    "JWT_EXPIRACION_MINUTOS debe ser un entero positivo"
                );
            }
            if (minutos <= 0) {
                throw new IllegalStateException(
                    "JWT_EXPIRACION_MINUTOS debe ser un entero positivo"
                );
            }
        }
        vigencia = Duration.ofMinutes(minutos);
    }

    public SesionInterna emitir(UUID usuarioId, String ci, RolInterno rol) {
        Instant ahora = Instant.now();
        Instant expira = ahora.plus(vigencia);
        String token = Jwts.builder()
            .issuer(EMISOR)
            .subject(usuarioId.toString())
            .claim("ci", ci)
            .claim("rol", rol.name())
            .issuedAt(Date.from(ahora))
            .expiration(Date.from(expira))
            .signWith(clave)
            .compact();
        return new SesionInterna(token, expira);
    }
}
