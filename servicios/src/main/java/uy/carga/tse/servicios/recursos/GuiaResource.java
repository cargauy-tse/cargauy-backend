package uy.carga.tse.servicios.recursos;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Providers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.FiltroGuiaParams;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.paginacion.PaginacionParams;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.evento.EventoRegistrado;
import uy.carga.tse.logica.evento.EventoViajeServicioLocal;
import uy.carga.tse.logica.guia.GuiaServicioLocal;

/**
 * Guias. Las de una empresa se listan en {@link GuiaEmpresaResource}; las del
 * chofer, en /guias/mias. Quien ve cada guia se chequea en la logica.
 */
@Path("/guias")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class GuiaResource {

    static final String PARTE_EVENTO = "evento";
    static final String PARTE_ARCHIVOS = "archivos";

    static final Set<String> CAMPOS_ORDENABLES = Set.of(
        "fecha",
        "origen",
        "destino",
        "estado",
        "pesoCarga",
        "creado"
    );

    @Inject
    GuiaServicioLocal guiaServicio;

    @Inject
    EventoViajeServicioLocal eventoServicio;

    @Inject
    Validator validador;

    @Context
    UriInfo uriInfo;

    // Para leer la parte "evento" con la misma configuracion de JSON-B que
    // los cuerpos JSON (ConfiguracionJson)
    @Context
    Providers providers;

    /** Solo para los encargados de la empresa de la guia. */
    @POST
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public Response crear(@Valid CrearGuiaDto dto) {
        DetalleGuiaDto creada = guiaServicio.crearGuia(dto);
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(creada.id().toString())
                .build()
        )
            .entity(creada)
            .build();
    }

    /**
     * Guias de todas las empresas. Filtros opcionales: search (matricula o
     * nombre de la empresa), estado, rubro y tipoCarga (se
     * repiten para pedir varios). Para funcionarios y autoridades.
     */
    @GET
    @RolesAllowed({ Roles.FUNCIONARIO, Roles.AUTORIDAD })
    public PaginaDto<ResumenGuiaFuncionarioDto> listarTodas(
        @BeanParam @Valid PaginacionParams params,
        @BeanParam FiltroGuiaParams filtro
    ) {
        return PaginaDto.de(
            guiaServicio.listarTodas(
                filtro.getSearch(),
                filtro.getEstado(),
                filtro.getRubro(),
                filtro.getTipoCarga(),
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    /**
     * Guias asignadas al chofer, con el detalle completo, de todas sus
     * empresas o solo de {@code empresaId}. {@code vigentes=true}: las que no
     * estan finalizadas ni no realizadas; {@code false}: solo esas; sin el
     * parametro: todas. {@code fechaDesde} (yyyy-MM-dd): solo las de ese dia
     * en adelante.
     */
    @GET
    @Path("/mias")
    @RolesAllowed(Roles.CHOFER)
    public PaginaDto<DetalleGuiaDto> listarMias(
        @QueryParam("empresaId") UUID empresaId,
        @QueryParam("vigentes") Boolean vigentes,
        @QueryParam("fechaDesde") String fechaDesde,
        @BeanParam @Valid PaginacionParams params
    ) {
        return PaginaDto.de(
            guiaServicio.listarMias(
                empresaId,
                vigentes,
                fechaDesde,
                params.toPageRequest(),
                params.toSorts(CAMPOS_ORDENABLES)
            )
        );
    }

    /**
     * Funcionarios: cualquier guia. Encargados: las de sus empresas. Choferes:
     * las que tienen asignadas.
     */
    @GET
    @Path("/{id}")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.AUTORIDAD,
        Roles.ENCARGADO_EMPRESA,
        Roles.CHOFER,
    })
    public DetalleGuiaDto obtener(@PathParam("id") UUID id) {
        return guiaServicio.obtener(id);
    }

    /**
     * Ruta esperada de la guia (polilinea de Google), con los mismos permisos
     * que el detalle. Ver CONTRATO_RUTA_GUIA_MOBILE.md.
     */
    @GET
    @Path("/{id}/ruta")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.AUTORIDAD,
        Roles.ENCARGADO_EMPRESA,
        Roles.CHOFER,
    })
    public RutaGuiaDto obtenerRuta(@PathParam("id") UUID id) {
        return guiaServicio.obtenerRuta(id);
    }

    /**
     * Recorrido real de la guia (polilinea y tramos fuera de la ruta
     * esperada), con los mismos permisos que el detalle. Mientras el viaje
     * esta en curso se lee del Sistema de Tracking y va creciendo.
     */
    @GET
    @Path("/{id}/recorrido")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.AUTORIDAD,
        Roles.ENCARGADO_EMPRESA,
        Roles.CHOFER,
    })
    public RecorridoGuiaDto obtenerRecorrido(@PathParam("id") UUID id) {
        return guiaServicio.obtenerRecorrido(id);
    }

    /**
     * Solo para los encargados de la empresa de la guia, y solo antes del
     * viaje.
     */
    @PUT
    @Path("/{id}")
    @RolesAllowed(Roles.ENCARGADO_EMPRESA)
    public DetalleGuiaDto modificar(
        @PathParam("id") UUID id,
        @Valid ModificarGuiaDto dto
    ) {
        return guiaServicio.modificarGuia(id, dto);
    }

    /**
     * Eventos del viaje en orden cronologico, con las fotos de los
     * incidentes. Funcionarios: los de cualquier guia. Encargados: los de las
     * guias de sus empresas. Choferes: los de las guias que tienen asignadas.
     */
    @GET
    @Path("/{id}/eventos")
    @RolesAllowed({
        Roles.FUNCIONARIO,
        Roles.AUTORIDAD,
        Roles.ENCARGADO_EMPRESA,
        Roles.CHOFER,
    })
    public List<DetalleEventoViajeDto> listarEventos(@PathParam("id") UUID id) {
        return eventoServicio.listar(id);
    }

    /**
     * Registra un evento del viaje. Solo para el chofer asignado a la guia.
     * <p>
     * Pensado para la app sin conexion: el {@code id} es un UUID aleatorio que
     * genera la app al registrar el evento, y reenviarlo devuelve el mismo
     * evento con 200 (201 la primera vez). La app los manda en orden, uno por
     * guia a la vez: ante un 2xx lo saca de la cola; ante un 4xx tambien (no
     * va a funcionar reintentandolo) y se lo muestra al chofer; ante un 5xx o
     * sin red lo reintenta mas tarde, sin mandar los que siguen.
     */
    @POST
    @Path("/{id}/eventos")
    @RolesAllowed(Roles.CHOFER)
    public Response registrarEvento(
        @PathParam("id") UUID id,
        @Valid CrearEventoViajeDto dto
    ) {
        return respuesta(eventoServicio.registrar(id, dto));
    }

    /**
     * Igual que {@link #registrarEvento}, con fotos (solo para INCIDENTE). En
     * multipart: la parte {@code evento} trae el mismo JSON (con cualquier
     * Content-Type, porque el FormData de React Native lo manda como
     * text/plain) y cada parte {@code archivos} una imagen. En un reenvio las
     * fotos se ignoran: quedan las del primer envio.
     */
    @POST
    @Path("/{id}/eventos")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @RolesAllowed(Roles.CHOFER)
    public Response registrarEventoConArchivos(
        @PathParam("id") UUID id,
        List<EntityPart> partes
    ) throws IOException {
        CrearEventoViajeDto dto = leerEvento(
            textoDe(partes, PARTE_EVENTO),
            providers
                .getContextResolver(
                    Jsonb.class,
                    MediaType.APPLICATION_JSON_TYPE
                )
                .getContext(CrearEventoViajeDto.class)
        ).orElseThrow(() ->
            new BadRequestException(
                "Falta la parte '" + PARTE_EVENTO + "' o no es un evento valido"
            )
        );
        // @Valid no aplica a una parte del multipart
        Set<ConstraintViolation<CrearEventoViajeDto>> violaciones =
            validador.validate(dto);
        if (!violaciones.isEmpty()) {
            throw new ConstraintViolationException(violaciones);
        }
        List<ArchivoSubido> archivos = partes
            .stream()
            .filter(p -> PARTE_ARCHIVOS.equals(p.getName()))
            .map(p ->
                new ArchivoSubido(p.getFileName().orElse(null), p.getContent())
            )
            .toList();
        return respuesta(eventoServicio.registrar(id, dto, archivos));
    }

    /** El evento de la parte multipart; vacio si falta o no es valido. */
    static Optional<CrearEventoViajeDto> leerEvento(String json, Jsonb jsonb) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(
                jsonb.fromJson(json, CrearEventoViajeDto.class)
            );
        } catch (JsonbException e) {
            return Optional.empty();
        }
    }

    private static String textoDe(List<EntityPart> partes, String nombre)
        throws IOException {
        for (EntityPart parte : partes) {
            if (nombre.equals(parte.getName())) {
                return new String(
                    parte.getContent().readAllBytes(),
                    StandardCharsets.UTF_8
                );
            }
        }
        return null;
    }

    /** 201 con Location la primera vez; 200 con el existente en un reenvio. */
    private Response respuesta(EventoRegistrado registrado) {
        DetalleEventoViajeDto evento = registrado.evento();
        if (!registrado.nuevo()) {
            return Response.ok(evento).build();
        }
        return Response.created(
            uriInfo
                .getAbsolutePathBuilder()
                .path(evento.id().toString())
                .build()
        )
            .entity(evento)
            .build();
    }
}
