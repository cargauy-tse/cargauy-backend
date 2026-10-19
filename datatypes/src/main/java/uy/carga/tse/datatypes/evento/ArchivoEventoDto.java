package uy.carga.tse.datatypes.evento;

public record ArchivoEventoDto(
    String nombre,
    // URL firmada; vence, asi que no hay que guardarla
    String url
) {}
