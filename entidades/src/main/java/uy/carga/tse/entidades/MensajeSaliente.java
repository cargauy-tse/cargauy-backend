package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Mensaje pendiente de publicar en Kafka (outbox). Se guarda en la misma
 * transaccion que el cambio que lo origina, asi que si esa transaccion se
 * deshace el mensaje tampoco existe, y si se confirma el mensaje no se
 * pierde aunque Kafka no este disponible. Se borra recien despues de
 * publicarlo.
 */
@Entity
@Table(name = "mensajes_salientes")
@Getter
@Setter
@NoArgsConstructor
public class MensajeSaliente extends EntidadBase {

    @Column(nullable = false)
    private String topico;

    @Column(nullable = false)
    private String clave;

    @Column(nullable = false, columnDefinition = "text")
    private String valor;

    /** Traza de la operacion que lo encolo (header W3C traceparent). */
    private String traceparent;
}
