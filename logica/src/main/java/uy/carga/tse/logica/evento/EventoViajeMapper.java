package uy.carga.tse.logica.evento;

import jakarta.persistence.DiscriminatorValue;
import java.math.BigDecimal;
import java.util.List;
import org.hibernate.Hibernate;
import org.locationtech.jts.geom.Point;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import uy.carga.tse.datatypes.evento.ArchivoEventoDto;
import uy.carga.tse.datatypes.evento.CrearEventoCargaDto;
import uy.carga.tse.datatypes.evento.CrearEventoDescargaDto;
import uy.carga.tse.datatypes.evento.CrearEventoFinDto;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoInicioDto;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoDescarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoIncidente;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.comun.ConfiguracionMappers;
import uy.carga.tse.logica.comun.Coordenadas;

/**
 * El id del evento viene del DTO (lo genera la app); la guia la asigna el
 * servicio.
 */
@Mapper(config = ConfiguracionMappers.class)
public interface EventoViajeMapper {
    /** Un tipo nuevo de DTO sin mapear no compila (el switch es exhaustivo). */
    default EventoViaje aEntidad(CrearEventoViajeDto dto) {
        return switch (dto) {
            case CrearEventoInicioDto d -> aEntidad(d);
            case CrearEventoCargaDto d -> aEntidad(d);
            case CrearEventoDescargaDto d -> aEntidad(d);
            case CrearEventoIncidenteDto d -> aEntidad(d);
            case CrearEventoFinDto d -> aEntidad(d);
        };
    }

    @Mapping(target = "guia", ignore = true)
    EventoInicio aEntidad(CrearEventoInicioDto dto);

    @Mapping(target = "guia", ignore = true)
    EventoCarga aEntidad(CrearEventoCargaDto dto);

    @Mapping(target = "guia", ignore = true)
    EventoDescarga aEntidad(CrearEventoDescargaDto dto);

    @Mapping(target = "guia", ignore = true)
    @Mapping(target = "descripcion", qualifiedByName = "recortar")
    EventoIncidente aEntidad(CrearEventoIncidenteDto dto);

    // El fin que manda el chofer nunca es autogenerado
    @Mapping(target = "guia", ignore = true)
    @Mapping(target = "autogenerado", constant = "false")
    EventoFin aEntidad(CrearEventoFinDto dto);

    // A mano: los campos propios de cada tipo no estan en EventoViaje
    default DetalleEventoViajeDto aDetalle(
        EventoViaje evento,
        @Context Adjuntos adjuntos
    ) {
        BigDecimal peso = switch (evento) {
            case EventoCarga c -> c.getPeso();
            case EventoDescarga d -> d.getPeso();
            default -> null;
        };
        List<ArchivoEventoDto> archivos =
            evento instanceof EventoIncidente i
                ? adjuntos
                      .todos(i, EventoIncidente.ADJUNTO_ARCHIVOS)
                      .stream()
                      .map(a ->
                          new ArchivoEventoDto(a.nombreArchivo(), a.url())
                      )
                      .toList()
                : null;
        return new DetalleEventoViajeDto(
            evento.getId(),
            evento.getGuia().getId(),
            tipo(evento),
            evento.getTimestamp(),
            peso,
            evento instanceof EventoIncidente i ? i.getDescripcion() : null,
            archivos,
            evento instanceof EventoFin f ? f.getAutogenerado() : null,
            aCoordenada(evento.getUbicacion()),
            evento.getCreado()
        );
    }

    // La ubicacion es opcional
    default Point aPunto(CoordenadaDto dto) {
        return dto == null ? null : Coordenadas.aPunto(dto);
    }

    default CoordenadaDto aCoordenada(Point punto) {
        return punto == null ? null : Coordenadas.aDto(punto);
    }

    @Named("recortar")
    default String recortar(String valor) {
        return valor.trim();
    }

    /** El valor del discriminador: INICIO, CARGA, DESCARGA, INCIDENTE o FIN. */
    static String tipo(EventoViaje evento) {
        return Hibernate.getClass(evento)
            .getAnnotation(DiscriminatorValue.class)
            .value();
    }
}
