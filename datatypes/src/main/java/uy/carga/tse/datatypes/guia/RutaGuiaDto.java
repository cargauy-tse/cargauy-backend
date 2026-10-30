package uy.carga.tse.datatypes.guia;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Ruta esperada de una guia, calculada con Google Routes API. Ver
 * CONTRATO_RUTA_GUIA_MOBILE.md.
 *
 * @param polilinea trazado en formato Encoded Polyline de Google (precision 5)
 * @param distanciaKm distancia de manejo segun Google, en km
 * @param duracionSegundos duracion estimada de manejo segun Google
 */
public record RutaGuiaDto(
    @NotBlank @Size(max = 500_000) String polilinea,
    @NotNull
    @PositiveOrZero
    @Digits(integer = 7, fraction = 3)
    BigDecimal distanciaKm,
    @NotNull @PositiveOrZero Integer duracionSegundos
) {}
