package uy.carga.tse.entidades;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.locationtech.jts.geom.LineString;

/**
 * Ruta esperada de una guia, calculada con Google Routes API al crearla o
 * modificarla. No extiende EntidadBase: se identifica por el id de la guia y
 * esta en una tabla aparte para que los listados de guias no carguen el
 * trazado.
 */
@Entity
@Table(name = "rutas_guia")
@Getter
@Setter
@NoArgsConstructor
public class RutaGuia {

    @Id
    @Column(name = "guia_id")
    private UUID guiaId;

    // SRID 4326: x = longitud, y = latitud
    @Column(nullable = false, columnDefinition = "geography(LineString,4326)")
    private LineString trazado;

    // Distancia de manejo segun Google, en km
    @Column(name = "distancia_km", nullable = false, precision = 10, scale = 3)
    private BigDecimal distanciaKm;

    // Duracion estimada de manejo segun Google
    @Column(name = "duracion_segundos", nullable = false)
    private int duracionSegundos;

    // Momento en que se guardo (al crear o modificar la guia)
    @Column(nullable = false)
    private Instant calculada;
}
