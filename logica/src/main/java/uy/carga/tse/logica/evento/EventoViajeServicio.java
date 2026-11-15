package uy.carga.tse.logica.evento;

import jakarta.annotation.Resource;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoIncidente;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.EtapaEvento;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.mensajeria.ColaMensajes;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.viaje.ViajeFinalizado;

@Stateless
public class EventoViajeServicio implements EventoViajeServicioLocal {

    // Margen para el reloj del dispositivo, que puede ir algo adelantado
    static final Duration TOLERANCIA_RELOJ = Duration.ofMinutes(5);

    static final int MAXIMO_ARCHIVOS = 5;

    static final String PREFIJO_TIPO_IMAGEN = "image/";

    @Inject
    EventoViajeRepositorio eventoRepositorio;

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    EventoViajeMapper eventoMapper;

    @Inject
    ArchivoServicioLocal servicioArchivos;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Inject
    ColaMensajes colaMensajes;

    // El caller es el id del usuario (ver IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Override
    public EventoRegistrado registrar(UUID guiaId, CrearEventoViajeDto dto) {
        return registrar(guiaId, dto, List.of());
    }

    @Override
    public EventoRegistrado registrar(
        UUID guiaId,
        CrearEventoViajeDto dto,
        List<ArchivoSubido> archivos
    ) {
        Guia guia = guiaRepositorio
            .conChofer(guiaId)
            .filter(this::esDelCaller)
            .orElseThrow(() -> guiaNoEncontrada(guiaId));

        // Antes que las reglas: el reenvio de un inicio ya registrado no es un
        // segundo inicio
        Optional<EventoViaje> existente = eventoRepositorio.findById(dto.id());
        if (existente.isPresent()) {
            return reenviado(existente.get(), guiaId);
        }

        if (dto.timestamp().isAfter(reloj.instant().plus(TOLERANCIA_RELOJ))) {
            throw new ValidacionNegocioException(
                CodigoError.FECHA_EVENTO_FUTURA,
                "El evento no puede ser posterior a la hora actual"
            );
        }

        EventoViaje evento = eventoMapper.aEntidad(dto);
        validarCantidadArchivos(evento, archivos);
        evento.setGuia(guia);
        EventoFin finActual =
            guia.getEstado() == EstadoGuia.FINALIZADA
                ? eventoRepositorio.fin(guiaId).orElse(null)
                : null;
        ReglasEvento.validar(guia, finActual, evento);

        // Si llego hasta aca con un fin registrado, es autogenerado y el del
        // chofer lo reemplaza
        if (evento.etapa() == EtapaEvento.CIERRE && finActual != null) {
            eventoRepositorio.delete(finActual);
        }
        EventoViaje registrado = eventoRepositorio.insert(evento);
        actualizarEstado(guia, registrado);
        if (evento.etapa() == EtapaEvento.CIERRE) {
            encolarAuditoria(guiaId, registrado.getId());
        } else if (finActual != null) {
            encolarAuditoria(guiaId, finActual.getId());
        }
        Adjuntos adjuntos = adjuntarImagenes(registrado, archivos);
        return new EventoRegistrado(
            eventoMapper.aDetalle(registrado, adjuntos),
            true
        );
    }

    @Override
    public List<DetalleEventoViajeDto> listar(UUID guiaId) {
        guiaRepositorio
            .conChofer(guiaId)
            .filter(this::puedeVer)
            .orElseThrow(() -> guiaNoEncontrada(guiaId));

        List<EventoViaje> eventos = eventoRepositorio.deGuia(guiaId);
        // Las fotos de todos los incidentes en una sola consulta
        Adjuntos adjuntos = servicioArchivos.adjuntos(
            EventoIncidente.ADJUNTO_ARCHIVOS,
            eventos
                .stream()
                .filter(EventoIncidente.class::isInstance)
                .toArray(EntidadBase[]::new)
        );
        return eventos
            .stream()
            .map(e -> eventoMapper.aDetalle(e, adjuntos))
            .toList();
    }

    @Override
    public void finalizarPorVencimiento(UUID guiaId) {
        Optional<Guia> guia = guiaRepositorio
            .findById(guiaId)
            .filter(g -> g.getEstado() == EstadoGuia.EN_CURSO);
        if (guia.isEmpty()) {
            return;
        }
        // Sin id: lo genera Hibernate
        EventoFin fin = new EventoFin();
        fin.setGuia(guia.get());
        fin.setTimestamp(reloj.instant());
        fin.setAutogenerado(true);
        EventoViaje registrado = eventoRepositorio.insert(fin);
        actualizarEstado(guia.get(), fin);
        encolarAuditoria(guiaId, registrado.getId());
    }

    /**
     * En la misma transaccion que el evento: si se deshace, no se audita un
     * viaje que no termino (3.4.3, paso 5).
     */
    private void encolarAuditoria(UUID guiaId, UUID finId) {
        colaMensajes.encolar(
            Topicos.VIAJE_FINALIZADO,
            guiaId.toString(),
            new ViajeFinalizado(guiaId, finId).aJson()
        );
    }

    private EventoRegistrado reenviado(EventoViaje evento, UUID guiaId) {
        if (!evento.getGuia().getId().equals(guiaId)) {
            throw new ConflictoException(
                CodigoError.ID_EVENTO_EN_USO,
                "El id " + evento.getId() + " ya es de otro evento"
            );
        }
        Adjuntos adjuntos =
            evento instanceof EventoIncidente
                ? servicioArchivos.adjuntos(
                      EventoIncidente.ADJUNTO_ARCHIVOS,
                      evento
                  )
                : Adjuntos.vacio();
        return new EventoRegistrado(
            eventoMapper.aDetalle(evento, adjuntos),
            false
        );
    }

    private static void validarCantidadArchivos(
        EventoViaje evento,
        List<ArchivoSubido> archivos
    ) {
        if (archivos.isEmpty()) {
            return;
        }
        if (!(evento instanceof EventoIncidente)) {
            throw new ValidacionNegocioException(
                CodigoError.ARCHIVOS_NO_PERMITIDOS,
                "Solo los incidentes pueden llevar archivos"
            );
        }
        if (archivos.size() > MAXIMO_ARCHIVOS) {
            throw new ValidacionNegocioException(
                CodigoError.DEMASIADOS_ARCHIVOS,
                "Un incidente puede llevar hasta " +
                    MAXIMO_ARCHIVOS +
                    " archivos"
            );
        }
    }

    /**
     * Adjunta los archivos al evento ya insertado. El tipo se detecta por el
     * contenido guardado: si alguno no es una imagen, el rollback deshace el
     * evento y borra del disco los archivos ya guardados.
     */
    private Adjuntos adjuntarImagenes(
        EventoViaje evento,
        List<ArchivoSubido> subidos
    ) {
        if (!(evento instanceof EventoIncidente)) {
            return Adjuntos.vacio();
        }
        List<Archivo> archivos = new ArrayList<>(subidos.size());
        for (ArchivoSubido subido : subidos) {
            Archivo archivo = servicioArchivos.adjuntar(
                evento,
                EventoIncidente.ADJUNTO_ARCHIVOS,
                subido
            );
            if (!archivo.getTipoMime().startsWith(PREFIJO_TIPO_IMAGEN)) {
                throw new ValidacionNegocioException(
                    CodigoError.ARCHIVO_NO_IMAGEN,
                    "Los archivos del incidente tienen que ser imagenes"
                );
            }
            archivos.add(archivo);
        }
        return Adjuntos.vacio().conTodos(
            evento,
            EventoIncidente.ADJUNTO_ARCHIVOS,
            archivos,
            servicioArchivos::url
        );
    }

    private void actualizarEstado(Guia guia, EventoViaje evento) {
        EstadoGuia estado = ReglasEvento.estadoTras(guia, evento);
        if (estado != guia.getEstado()) {
            guia.setEstado(estado);
            guiaRepositorio.update(guia);
        }
    }

    /**
     * Funcionarios y autoridades, el chofer asignado y los encargados de la
     * empresa de la guia.
     */
    private boolean puedeVer(Guia guia) {
        return (
            contexto.isCallerInRole(Roles.FUNCIONARIO) ||
            contexto.isCallerInRole(Roles.AUTORIDAD) ||
            esDelCaller(guia) ||
            accesoEmpresa.esEncargadoDe(guia.getEmpresa().getId())
        );
    }

    private boolean esDelCaller(Guia guia) {
        return (
            guia.getChofer() != null &&
            guia
                .getChofer()
                .getUsuario()
                .getId()
                .toString()
                .equals(contexto.getCallerPrincipal().getName())
        );
    }

    private static RecursoNoEncontradoException guiaNoEncontrada(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.GUIA_NO_ENCONTRADA,
            "Guia no encontrada: " + id
        );
    }
}
