package uy.carga.tse.datatypes.evento;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CoordenadaDto;

public record DetalleEventoViajeDto(
    UUID id,
    UUID guiaId,
    // INICIO, CARGA, DESCARGA, INCIDENTE o FIN
    String tipo,
    // Cuando ocurrio, segun el dispositivo
    Instant timestamp,
    // Solo en CARGA y DESCARGA, en kg
    BigDecimal peso,
    // Solo en INCIDENTE
    String descripcion,
    // Solo en INCIDENTE (vacia si no tiene), en orden de alta
    List<ArchivoEventoDto> archivos,
    // Solo en FIN: true si lo genero el sistema
    Boolean autogenerado,
    // Donde ocurrio, segun el dispositivo; null si no la informo
    CoordenadaDto ubicacion,
    // Cuando lo recibio el servidor
    Instant creado
) {}
