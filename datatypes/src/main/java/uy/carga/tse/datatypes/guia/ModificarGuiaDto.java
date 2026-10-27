package uy.carga.tse.datatypes.guia;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Reemplaza todos los datos de la guia. La empresa no se puede cambiar. */
public record ModificarGuiaDto(
    @NotBlank String rubroCliente,
    @NotBlank String tipoCarga,
    // Peso declarado de la carga, en kg
    @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal pesoCarga,
    @NotNull LocalDate fecha,
    @NotBlank @Size(max = 255) String origen,
    @NotBlank @Size(max = 255) String destino,
    @NotNull @Valid CoordenadaDto ubicacionOrigen,
    @NotNull @Valid CoordenadaDto ubicacionDestino,
    // Ruta calculada con Google Routes API entre origen y destino
    @NotNull @Valid RutaGuiaDto rutaEsperada,
    // Opcional; null le quita el vehiculo a la guia
    UUID vehiculoId,
    // Opcional. Id del usuario chofer; null le quita el chofer a la guia
    UUID choferId
) {}
