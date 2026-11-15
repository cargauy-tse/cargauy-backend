package uy.carga.tse.logica.guia;

import jakarta.annotation.Resource;
import jakarta.data.Order;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.RutaGuia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.comun.Busqueda;
import uy.carga.tse.logica.comun.Coordenadas;
import uy.carga.tse.logica.comun.Fechas;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.Polilineas;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;
import uy.carga.tse.logica.viaje.ConsultaRecorrido;

@Stateless
public class GuiaServicio implements GuiaServicioLocal {

    // La fecha de la guia es local a Uruguay, no UTC
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    // Guias cuyo viaje ya termino o no se hizo; el resto son las vigentes
    static final EnumSet<EstadoGuia> NO_VIGENTES = EnumSet.of(
        EstadoGuia.FINALIZADA,
        EstadoGuia.NO_REALIZADA
    );

    // Distancia maxima entre el origen (destino) de la guia y el primer
    // (ultimo) punto de la ruta: Google ajusta los extremos a la calle
    static final double TOLERANCIA_EXTREMOS_RUTA_METROS = 1_000;

    // Tope de puntos de la ruta, para acotar el tamaño del pedido
    static final int MAXIMO_PUNTOS_RUTA = 20_000;

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    ChoferRepositorio choferRepositorio;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Inject
    RutaGuiaRepositorio rutaGuiaRepositorio;

    @Inject
    ConsultaRecorrido consultaRecorrido;

    @Inject
    GuiaMapper guiaMapper;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Override
    public DetalleGuiaDto crearGuia(CrearGuiaDto dto) {
        Empresa empresa = empresaDelEncargado(dto.empresaId());
        validarFechaYUbicaciones(
            dto.fecha(),
            dto.ubicacionOrigen(),
            dto.ubicacionDestino()
        );
        LineString trazado = trazado(
            dto.rutaEsperada(),
            dto.ubicacionOrigen(),
            dto.ubicacionDestino()
        );

        Guia guia = guiaMapper.aEntidad(dto);
        guia.setEmpresa(empresa);
        asignar(guia, dto.vehiculoId(), dto.choferId());
        Guia creada = guiaRepositorio.insert(guia);
        guardarRuta(creada.getId(), trazado, dto.rutaEsperada());
        return detalle(creada);
    }

    @Override
    public DetalleGuiaDto modificarGuia(UUID id, ModificarGuiaDto dto) {
        Guia guia = guiaRepositorio
            .conChofer(id)
            .filter(g -> accesoEmpresa.esEncargadoDe(g.getEmpresa().getId()))
            .orElseThrow(() -> guiaNoEncontrada(id));
        empresaActiva(guia.getEmpresa().getId());
        if (!modificable(guia)) {
            throw new ConflictoException(
                CodigoError.GUIA_NO_MODIFICABLE,
                "La guia ya no se puede modificar: su fecha ya llego o paso"
            );
        }
        validarFechaYUbicaciones(
            dto.fecha(),
            dto.ubicacionOrigen(),
            dto.ubicacionDestino()
        );
        LineString trazado = trazado(
            dto.rutaEsperada(),
            dto.ubicacionOrigen(),
            dto.ubicacionDestino()
        );

        guiaMapper.actualizar(dto, guia);
        asignar(guia, dto.vehiculoId(), dto.choferId());
        Guia modificada = guiaRepositorio.update(guia);
        guardarRuta(id, trazado, dto.rutaEsperada());
        return detalle(modificada);
    }

    @Override
    public DetalleGuiaDto obtener(UUID id) {
        return guiaRepositorio
            .conChofer(id)
            .filter(this::puedeVer)
            .map(this::detalle)
            .orElseThrow(() -> guiaNoEncontrada(id));
    }

    @Override
    public RutaGuiaDto obtenerRuta(UUID id) {
        guiaRepositorio
            .conChofer(id)
            .filter(this::puedeVer)
            .orElseThrow(() -> guiaNoEncontrada(id));
        return rutaGuiaRepositorio
            .findById(id)
            .map(r ->
                new RutaGuiaDto(
                    Polilineas.codificar(r.getTrazado()),
                    r.getDistanciaKm(),
                    r.getDuracionSegundos()
                )
            )
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.RUTA_NO_ENCONTRADA,
                    "La guia no tiene ruta guardada: " + id
                )
            );
    }

    @Override
    public RecorridoGuiaDto obtenerRecorrido(UUID id) {
        guiaRepositorio
            .conChofer(id)
            .filter(this::puedeVer)
            .orElseThrow(() -> guiaNoEncontrada(id));
        return consultaRecorrido
            .de(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.RECORRIDO_NO_ENCONTRADO,
                    "La guia no tiene recorrido: " + id
                )
            );
    }

    @Override
    public Page<ResumenGuiaDto> listarPorEmpresa(
        UUID empresaId,
        String search,
        List<String> estados,
        List<String> rubros,
        List<String> tiposCarga,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Set<EstadoGuia> filtroEstados = parsearEstados(estados);
        Set<Rubro> filtroRubros = parsearRubros(rubros);
        Set<TipoCarga> filtroTipos = parsearTiposCarga(tiposCarga);
        Order<Guia> orden = Persistencia.orden(sorts);
        Page<Guia> pagina;
        if (veTodas()) {
            if (empresaRepositorio.findById(empresaId).isEmpty()) {
                throw empresaNoEncontrada(empresaId);
            }
            pagina = guiaRepositorio.porEmpresa(
                empresaId,
                filtroEstados,
                filtroRubros,
                filtroTipos,
                Busqueda.patron(search),
                pageRequest,
                orden
            );
        } else if (accesoEmpresa.esEncargadoDe(empresaId)) {
            pagina = guiaRepositorio.porEmpresa(
                empresaId,
                filtroEstados,
                filtroRubros,
                filtroTipos,
                Busqueda.patron(search),
                pageRequest,
                orden
            );
        } else if (
            contexto.isCallerInRole(Roles.CHOFER) &&
            choferRepositorio.deEmpresa(caller(), empresaId).isPresent()
        ) {
            pagina = guiaRepositorio.deChofer(
                caller(),
                empresaId,
                filtroEstados,
                null,
                pageRequest,
                orden
            );
        } else {
            throw empresaNoEncontrada(empresaId);
        }
        Map<UUID, AsignacionGuia> porGuia = asignaciones(pagina.content());
        return Persistencia.mapear(pagina, g ->
            guiaMapper.aResumen(g, porGuia.get(g.getId()))
        );
    }

    @Override
    public Page<ResumenGuiaFuncionarioDto> listarTodas(
        String search,
        List<String> estados,
        List<String> rubros,
        List<String> tiposCarga,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Set<EstadoGuia> filtroEstados = parsearEstados(estados);
        Set<Rubro> filtroRubros = parsearRubros(rubros);
        Set<TipoCarga> filtroTipos = parsearTiposCarga(tiposCarga);
        String patron = Busqueda.patron(search);
        Order<Guia> orden = Persistencia.orden(sorts);
        Page<Guia> pagina = Busqueda.SIN_FILTRO.equals(patron)
            ? guiaRepositorio.todas(
                  filtroEstados,
                  filtroRubros,
                  filtroTipos,
                  pageRequest,
                  orden
              )
            : guiaRepositorio.todasConBusqueda(
                  filtroEstados,
                  filtroRubros,
                  filtroTipos,
                  patron,
                  pageRequest,
                  orden
              );
        Map<UUID, AsignacionGuia> porGuia = asignaciones(pagina.content());
        return Persistencia.mapear(pagina, g ->
            guiaMapper.aResumenFuncionario(g, porGuia.get(g.getId()))
        );
    }

    @Override
    public Page<DetalleGuiaDto> listarMias(
        UUID empresaId,
        Boolean vigentes,
        String fechaDesde,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Set<EstadoGuia> estados =
            vigentes == null
                ? EnumSet.allOf(EstadoGuia.class)
                : vigentes
                  ? EnumSet.complementOf(NO_VIGENTES)
                  : NO_VIGENTES;
        Page<Guia> pagina = guiaRepositorio.deChofer(
            caller(),
            empresaId,
            estados,
            fechaDesde == null ? null : Fechas.parsear(fechaDesde),
            pageRequest,
            Persistencia.orden(sorts)
        );
        Map<UUID, AsignacionGuia> porGuia = asignaciones(pagina.content());
        return Persistencia.mapear(pagina, g ->
            guiaMapper.aDetalle(g, porGuia.get(g.getId()))
        );
    }

    @Override
    public List<ResumenVehiculoDto> vehiculosDisponibles(
        UUID empresaId,
        String fecha,
        BigDecimal pesoCarga,
        UUID guiaExcluida
    ) {
        empresaDelEncargado(empresaId);
        LocalDate dia = Fechas.parsear(fecha);
        Map<UUID, Long> viajes = contar(
            guiaRepositorio.vehiculosConGuia(dia, guiaExcluida)
        );
        return vehiculoRepositorio
            .todosDeEmpresa(empresaId)
            .stream()
            .filter(v -> impedimento(v, dia, pesoCarga) == null)
            .map(v ->
                guiaMapper.aResumenVehiculo(v, viajesDe(viajes, v.getId()))
            )
            .toList();
    }

    @Override
    public List<ChoferDisponibleDto> choferesDisponibles(
        UUID empresaId,
        String fecha,
        UUID guiaExcluida
    ) {
        empresaDelEncargado(empresaId);
        Map<UUID, Long> viajes = contar(
            guiaRepositorio.choferesConGuia(Fechas.parsear(fecha), guiaExcluida)
        );
        return choferRepositorio
            .activosDeEmpresa(empresaId)
            .stream()
            .map(c ->
                guiaMapper.aChoferDisponible(
                    c,
                    viajesDe(viajes, c.getUsuario().getId())
                )
            )
            .toList();
    }

    /** Cuantas veces aparece cada id (una por guia). */
    private static Map<UUID, Long> contar(List<UUID> ids) {
        return ids
            .stream()
            .collect(
                Collectors.groupingBy(
                    Function.identity(),
                    Collectors.counting()
                )
            );
    }

    private static int viajesDe(Map<UUID, Long> viajes, UUID id) {
        return viajes.getOrDefault(id, 0L).intValue();
    }

    /** Detalle de la guia con la matricula y el nombre del chofer. */
    private DetalleGuiaDto detalle(Guia guia) {
        return guiaMapper.aDetalle(
            guia,
            asignaciones(List.of(guia)).get(guia.getId())
        );
    }

    /**
     * Matricula y nombre del chofer de cada guia, por id de guia. Una sola
     * consulta para toda la pagina; ninguna si no hay guias.
     */
    private Map<UUID, AsignacionGuia> asignaciones(List<Guia> guias) {
        if (guias.isEmpty()) {
            // no Map.of(): su get(null) tira NullPointerException
            return Collections.emptyMap();
        }
        return guiaRepositorio
            .asignaciones(guias.stream().map(Guia::getId).toList())
            .stream()
            .collect(
                Collectors.toMap(
                    AsignacionGuia::guiaId,
                    Function.identity(),
                    (a, b) -> a
                )
            );
    }

    /**
     * Estados del filtro del listado; todos si no se pide ninguno.
     *
     * @throws ValidacionNegocioException con ESTADO_GUIA_INVALIDO
     */
    static Set<EstadoGuia> parsearEstados(List<String> valores) {
        if (valores == null) {
            return EnumSet.allOf(EstadoGuia.class);
        }
        Set<EstadoGuia> estados = EnumSet.noneOf(EstadoGuia.class);
        for (String valor : valores) {
            if (valor == null || valor.isBlank()) {
                continue;
            }
            try {
                estados.add(
                    EstadoGuia.valueOf(valor.trim().toUpperCase(Locale.ROOT))
                );
            } catch (IllegalArgumentException e) {
                throw new ValidacionNegocioException(
                    CodigoError.ESTADO_GUIA_INVALIDO,
                    "Estado de guia invalido: " +
                        valor +
                        ". Valores posibles: " +
                        Arrays.toString(EstadoGuia.values())
                );
            }
        }
        return estados.isEmpty() ? EnumSet.allOf(EstadoGuia.class) : estados;
    }

    static Set<Rubro> parsearRubros(List<String> valores) {
        return parsearEnum(
            Rubro.class,
            valores,
            CodigoError.RUBRO_INVALIDO,
            "Rubro"
        );
    }

    static Set<TipoCarga> parsearTiposCarga(List<String> valores) {
        return parsearEnum(
            TipoCarga.class,
            valores,
            CodigoError.TIPO_CARGA_INVALIDO,
            "Tipo de carga"
        );
    }

    /** Vacio o null: todos los valores del enum (no filtra). */
    private static <E extends Enum<E>> Set<E> parsearEnum(
        Class<E> tipo,
        List<String> valores,
        CodigoError codigo,
        String nombre
    ) {
        Set<E> elegidos = EnumSet.noneOf(tipo);
        if (valores != null) {
            for (String valor : valores) {
                if (valor == null || valor.isBlank()) {
                    continue;
                }
                try {
                    elegidos.add(
                        Enum.valueOf(
                            tipo,
                            valor.trim().toUpperCase(Locale.ROOT)
                        )
                    );
                } catch (IllegalArgumentException e) {
                    throw new ValidacionNegocioException(
                        codigo,
                        nombre +
                            " invalido: " +
                            valor +
                            ". Valores posibles: " +
                            Arrays.toString(tipo.getEnumConstants())
                    );
                }
            }
        }
        return elegidos.isEmpty() ? EnumSet.allOf(tipo) : elegidos;
    }

    private void validarFechaYUbicaciones(
        LocalDate fecha,
        CoordenadaDto origen,
        CoordenadaDto destino
    ) {
        if (fecha.isBefore(hoy())) {
            throw new ValidacionNegocioException(
                CodigoError.FECHA_PASADA,
                "La fecha de la guia no puede ser anterior a hoy"
            );
        }
        if (origen.equals(destino)) {
            throw new ValidacionNegocioException(
                CodigoError.ORIGEN_IGUAL_DESTINO,
                "El origen y el destino no pueden coincidir"
            );
        }
    }

    /**
     * Trazado de la ruta, que tiene que ser una polilinea valida con
     * coordenadas validas y empezar y terminar cerca del origen y el destino.
     *
     * @throws ValidacionNegocioException con RUTA_INVALIDA
     */
    static LineString trazado(
        RutaGuiaDto ruta,
        CoordenadaDto origen,
        CoordenadaDto destino
    ) {
        LineString trazado;
        try {
            trazado = Polilineas.decodificar(ruta.polilinea());
        } catch (IllegalArgumentException e) {
            throw rutaInvalida(e.getMessage());
        }
        if (trazado.getNumPoints() > MAXIMO_PUNTOS_RUTA) {
            throw rutaInvalida(
                "La ruta tiene mas de " + MAXIMO_PUNTOS_RUTA + " puntos"
            );
        }
        for (Coordinate c : trazado.getCoordinates()) {
            if (Math.abs(c.getY()) > 90 || Math.abs(c.getX()) > 180) {
                throw rutaInvalida("La ruta tiene coordenadas invalidas");
            }
        }
        if (
            Polilineas.distanciaMetros(
                trazado.getCoordinateN(0),
                Coordenadas.aPunto(origen)
            ) > TOLERANCIA_EXTREMOS_RUTA_METROS
        ) {
            throw rutaInvalida("La ruta no empieza en el origen de la guia");
        }
        if (
            Polilineas.distanciaMetros(
                trazado.getCoordinateN(trazado.getNumPoints() - 1),
                Coordenadas.aPunto(destino)
            ) > TOLERANCIA_EXTREMOS_RUTA_METROS
        ) {
            throw rutaInvalida("La ruta no termina en el destino de la guia");
        }
        return trazado;
    }

    private static ValidacionNegocioException rutaInvalida(String mensaje) {
        return new ValidacionNegocioException(
            CodigoError.RUTA_INVALIDA,
            mensaje
        );
    }

    /** Inserta o reemplaza la ruta de la guia. */
    private void guardarRuta(UUID guiaId, LineString trazado, RutaGuiaDto dto) {
        RutaGuia ruta = new RutaGuia();
        ruta.setGuiaId(guiaId);
        ruta.setTrazado(trazado);
        ruta.setDistanciaKm(dto.distanciaKm());
        ruta.setDuracionSegundos(dto.duracionSegundos());
        ruta.setCalculada(reloj.instant());
        rutaGuiaRepositorio.save(ruta);
    }

    /**
     * Asigna (o quita, si es null) el vehiculo y el chofer, validandolos contra
     * los datos actuales de la guia, y recalcula el estado.
     */
    private void asignar(Guia guia, UUID vehiculoId, UUID choferId) {
        guia.setVehiculo(
            vehiculoId != null ? vehiculoHabilitado(vehiculoId, guia) : null
        );
        guia.setChofer(
            choferId != null
                ? chofer(choferId, guia.getEmpresa().getId())
                : null
        );
        guia.setEstado(
            guia.getVehiculo() != null && guia.getChofer() != null
                ? EstadoGuia.PENDIENTE
                : EstadoGuia.INCOMPLETA
        );
    }

    /**
     * Solo antes del dia del viaje: si la fecha llego o paso ya no se puede.
     * Ademas no puede estar iniciada ni
     * marcada como no realizada.
     */
    private boolean modificable(Guia guia) {
        return (
            guia.getFecha().isAfter(hoy()) &&
            (guia.getEstado() == EstadoGuia.INCOMPLETA ||
                guia.getEstado() == EstadoGuia.PENDIENTE)
        );
    }

    /**
     * Los funcionarios y las autoridades ven cualquier guia, los encargados
     * las de sus empresas y los choferes las que tienen asignadas.
     */
    private boolean puedeVer(Guia guia) {
        if (veTodas()) {
            return true;
        }
        if (contexto.isCallerInRole(Roles.CHOFER)) {
            return (
                guia.getChofer() != null &&
                guia.getChofer().getUsuario().getId().equals(caller())
            );
        }
        return accesoEmpresa.esEncargadoDe(guia.getEmpresa().getId());
    }

    /** Funcionarios y autoridades ven las guias de cualquier empresa. */
    private boolean veTodas() {
        return (
            contexto.isCallerInRole(Roles.FUNCIONARIO) ||
            contexto.isCallerInRole(Roles.AUTORIDAD)
        );
    }

    /**
     * Empresa del caller, que tiene que estar activa. Al que no es encargado
     * de la empresa se le responde como si no existiera, para no revelar que
     * existe.
     */
    private Empresa empresaDelEncargado(UUID empresaId) {
        if (!accesoEmpresa.esEncargadoDe(empresaId)) {
            throw empresaNoEncontrada(empresaId);
        }
        return empresaActiva(empresaId);
    }

    /**
     * Una empresa dada de baja no registra guias nuevas, no modifica las que
     * tiene ni ofrece vehiculos o choferes para asignar.
     *
     * @throws ConflictoException con EMPRESA_DADA_DE_BAJA
     */
    private Empresa empresaActiva(UUID empresaId) {
        Empresa empresa = empresaRepositorio
            .findById(empresaId)
            .orElseThrow(() -> empresaNoEncontrada(empresaId));
        AccesoEmpresa.exigirActiva(empresa);
        return empresa;
    }

    private LocalDate hoy() {
        return LocalDate.ofInstant(reloj.instant(), ZONA);
    }

    private UUID caller() {
        return UUID.fromString(contexto.getCallerPrincipal().getName());
    }

    /**
     * Vehiculo de la empresa de la guia, con capacidad para la carga e ITV y
     * PNC vigentes en la fecha de la guia (inclusive el dia del vencimiento).
     * Si es de otra empresa se responde como si no existiera.
     */
    private Vehiculo vehiculoHabilitado(UUID vehiculoId, Guia guia) {
        Vehiculo vehiculo = vehiculoRepositorio
            .findById(vehiculoId)
            .filter(v ->
                v.getEmpresa().getId().equals(guia.getEmpresa().getId())
            )
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.VEHICULO_NO_ENCONTRADO,
                    "Vehiculo no encontrado: " + vehiculoId
                )
            );
        LocalDate fecha = guia.getFecha();
        CodigoError impedimento = impedimento(
            vehiculo,
            fecha,
            guia.getPesoCarga()
        );
        if (impedimento != null) {
            throw new ValidacionNegocioException(
                impedimento,
                mensaje(impedimento, fecha)
            );
        }
        return vehiculo;
    }

    private static String mensaje(CodigoError impedimento, LocalDate fecha) {
        return switch (impedimento) {
            case CAPACIDAD_EXCEDIDA -> "La carga excede la capacidad";
            case ITV_NO_VIGENTE -> "Sin ITV vigente para el " + fecha;
            default -> "Sin PNC vigente para el " + fecha;
        };
    }

    /**
     * Por que el vehiculo no puede hacer un viaje con ese peso en esa fecha
     * (capacidad, ITV o PNC; vigentes inclusive el dia del vencimiento), o
     * null si puede.
     */
    static CodigoError impedimento(
        Vehiculo vehiculo,
        LocalDate fecha,
        BigDecimal pesoCarga
    ) {
        if (pesoCarga.compareTo(vehiculo.getCapacidad()) > 0) {
            return CodigoError.CAPACIDAD_EXCEDIDA;
        }
        InspeccionTecnicaVehicular itv =
            vehiculo.getInspeccionTecnicaVehicular();
        if (itv == null || itv.getFechaVencimiento().isBefore(fecha)) {
            return CodigoError.ITV_NO_VIGENTE;
        }
        PermisoNacionalDeCirculacion pnc =
            vehiculo.getPermisoNacionalDeCirculacion();
        if (pnc == null || pnc.getFechaVencimiento().isBefore(fecha)) {
            return CodigoError.PNC_NO_VIGENTE;
        }
        return null;
    }

    /** Si no trabaja para la empresa se responde como si no existiera. */
    private Chofer chofer(UUID usuarioId, UUID empresaId) {
        return choferRepositorio
            .deEmpresa(usuarioId, empresaId)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CHOFER_NO_ENCONTRADO,
                    "Chofer no encontrado: " + usuarioId
                )
            );
    }

    private static RecursoNoEncontradoException guiaNoEncontrada(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.GUIA_NO_ENCONTRADA,
            "Guia no encontrada: " + id
        );
    }

    private static RecursoNoEncontradoException empresaNoEncontrada(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.EMPRESA_NO_ENCONTRADA,
            "Empresa no encontrada: " + id
        );
    }
}
