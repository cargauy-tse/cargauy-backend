package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import uy.carga.tse.entidades.enums.Rol;

/**
 * Ticket de un solo uso con el que la app movil canjea un login con gub.uy por
 * el JWT de sesion. Vive segundos: no extiende {@link EntidadBase} y su id no
 * es un UUID generado sino el hash del ticket, para que la tabla no guarde
 * tickets utilizables.
 */
@Entity
@Table(name = "tickets_login_movil")
@Getter
@Setter
@NoArgsConstructor
public class TicketLoginMovil {

    // SHA-256 del ticket, en base64url
    @Id
    @Column(length = 64)
    private String id;

    // Sin asociacion: el canje solo necesita el id para emitir el JWT
    @Column(name = "usuario_id", nullable = false)
    private UUID usuarioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Rol rol;

    // base64url(SHA-256(verifier)) que envio la app al iniciar el login
    @Column(nullable = false, length = 64)
    private String challenge;

    @Column(nullable = false)
    private Instant expira;
}
