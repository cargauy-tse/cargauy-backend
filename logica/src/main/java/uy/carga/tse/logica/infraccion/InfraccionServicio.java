package uy.carga.tse.logica.infraccion;

import jakarta.annotation.Resource;
import jakarta.data.exceptions.OptimisticLockingFailureException;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.persistence.OptimisticLockException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
import uy.carga.tse.entidades.AuditoriaInfraccion;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.Descargo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.Resolucion;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.mensajeria.ColaMensajes;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.notificacion.NotificacionServicioLocal;
import uy.carga.tse.logica.usuario.UsuarioRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

@Stateless
public class InfraccionServicio implements InfraccionServicioLocal {

    // Las fechas del descargo y la resolucion son locales a Uruguay
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    // Largo de la columna clave_hecho
    static final int LARGO_MAXIMO_CLAVE = 255;

    private static final Logger log = LoggerFactory.getLogger(
        InfraccionServicio.class
    );

    @Inject
    InfraccionRepositorio infraccionRepositorio;

    @Inject
    DescargoRepositorio descargoRepositorio;

    @Inject
    ResolucionRepositorio resolucionRepositorio;

    @Inject
    AuditoriaInfraccionRepositorio auditoriaRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    InfraccionMapper infraccionMapper;

    @Inject
    NotificacionServicioLocal notificacionServicio;

    // Dispara la verificacion de recurrencias al confirmar (ver
    // ConsumidorInfraccionesConfirmadas)
    @Inject
    ColaMensajes colaMensajes;

    @Inject
    FirmaActas firmaActas;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Override
    public ResultadoInfraccion registrar(NuevaInfraccion nueva) {
        validar(nueva);
        Optional<UUID> existente = infraccionRepositorio.idPorClaveHecho(
            nueva.claveHecho()
        );
        if (existente.isPresent()) {
            log.debug(
                "Hecho ya registrado, no se genera otro caso: {}",
                nueva.claveHecho()
            );
            return new ResultadoInfraccion(existente.get(), false);
        }

        Vehiculo vehiculo =
            nueva.vehiculoId() == null
                ? null
                : vehiculoRepositorio
                      .findById(nueva.vehiculoId())
                      .orElseThrow(() ->
                          new RecursoNoEncontradoException(
                              CodigoError.VEHICULO_NO_ENCONTRADO,
                              "Vehiculo no encontrado: " + nueva.vehiculoId()
                          )
                      );
        Empresa empresa = empresaResponsable(nueva, vehiculo);
        // El caso nace notificado, con el plazo de descargo ya corriendo
        ConfiguracionSistema configuracion = configuracionRepositorio
            .actual()
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );
        Instant ahora = reloj.instant();

        Infraccion infraccion = infraccionMapper.aEntidad(nueva);
        infraccion.setEmpresa(empresa);
        infraccion.setVehiculo(vehiculo);
        infraccion.setLimiteDescargo(
            ahora.plus(configuracion.getPeriodoDescargo())
        );
        // La unique de clave_hecho cubre la carrera entre dos detecciones del
        // mismo hecho: la segunda falla y su transaccion se deshace
        infraccion = infraccionRepositorio.insert(infraccion);

        // En la misma transaccion: el caso y sus avisos se guardan juntos
        notificacionServicio.notificarNueva(infraccion);
        // Una sola entrada para deteccion y aviso: no hay dos filas con el
        // mismo instante que ordenar
        auditoriaRepositorio.registrar(
            infraccion,
            AccionInfraccion.DETECCION,
            null,
            EstadoInfraccion.NOTIFICADA,
            null,
            ahora
        );
        log.info(
            "Infraccion {} detectada ({}, empresa {})",
            infraccion.getId(),
            nueva.tipo(),
            empresa.getId()
        );
        return new ResultadoInfraccion(infraccion.getId(), true);
    }

    @Override
    public Page<ResumenInfraccionDto> bandeja(
        String estado,
        String tipo,
        UUID empresaId,
        PageRequest pageRequest
    ) {
        // las autoridades tambien las listan, de solo lectura
        if (
            !contexto.isCallerInRole(Roles.FUNCIONARIO) &&
            !contexto.isCallerInRole(Roles.AUTORIDAD)
        ) {
            throw new AccesoDenegadoException(
                CodigoError.OPERACION_NO_PERMITIDA,
                "Solo los funcionarios y las autoridades listan todas las infracciones"
            );
        }
        return Persistencia.mapear(
            infraccionRepositorio.bandeja(
                infraccionMapper.parsearEstado(estado),
                infraccionMapper.parsearTipo(tipo),
                empresaId,
                pageRequest
            ),
            infraccionMapper::aResumen
        );
    }

    @Override
    public Page<ResumenInfraccionDto> listarDeEmpresa(
        UUID empresaId,
        PageRequest pageRequest
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return Persistencia.mapear(
            infraccionRepositorio.deEmpresa(empresaId, pageRequest),
            infraccionMapper::aResumen
        );
    }

    @Override
    public DetalleInfraccionDto obtener(UUID id) {
        return detalle(buscarVisible(id));
    }

    // Sin transaccion propia: la consulta y el chequeo de acceso abren la suya
    // y la conexion no queda tomada mientras se arma el PDF
    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public ActaInfraccion acta(UUID id) {
        DatosActaInfraccion datos = infraccionRepositorio
            .paraActa(id)
            .orElseThrow(() -> noEncontrada(id));
        if (!veTodas() && !accesoEmpresa.esEncargadoDe(datos.empresaId())) {
            throw noEncontrada(id);
        }
        Instant emitida = reloj.instant();
        byte[] pdf = firmaActas.firmar(
            ActaInfraccionPdf.generar(datos, emitida),
            "Acta de infracción Nº " + ActaInfraccionPdf.numero(id),
            emitida
        );
        return new ActaInfraccion(ActaInfraccionPdf.nombreArchivo(id), pdf);
    }

    @Override
    public DetalleInfraccionDto presentarDescargo(
        UUID id,
        CrearDescargoDto dto
    ) {
        Infraccion infraccion = buscar(id);
        if (!esEncargadoDe(infraccion)) {
            throw noEncontrada(id);
        }
        EstadoInfraccion anterior = infraccion.getEstado();
        // Primero la transicion (ej. ya resuelta) y despues el plazo
        ReglasInfraccion.transicionar(infraccion, EstadoInfraccion.EN_DESCARGO);
        Instant ahora = reloj.instant();
        if (
            infraccion.getLimiteDescargo() != null &&
            ahora.isAfter(infraccion.getLimiteDescargo())
        ) {
            throw new ConflictoException(
                CodigoError.PLAZO_DESCARGO_VENCIDO,
                "El plazo para presentar el descargo vencio el " +
                    infraccion.getLimiteDescargo()
            );
        }

        Usuario autor = caller();
        Descargo descargo = infraccionMapper.aDescargo(dto);
        descargo.setFecha(LocalDate.ofInstant(ahora, ZONA));
        descargo.setInfraccion(infraccion);
        descargo.setAutor(autor);
        // En memoria tambien, para el detalle que se devuelve
        infraccion.setDescargo(descargoRepositorio.insert(descargo));

        actualizar(infraccion);
        auditoriaRepositorio.registrar(
            infraccion,
            AccionInfraccion.PRESENTACION_DESCARGO,
            anterior,
            infraccion.getEstado(),
            autor,
            reloj.instant()
        );
        return detalle(infraccion);
    }

    @Override
    public DetalleInfraccionDto resolver(UUID id, ResolverInfraccionDto dto) {
        exigirFuncionario();
        EstadoInfraccion destino = infraccionMapper.parsearDecision(
            dto.decision()
        );
        Infraccion infraccion = buscar(id);
        EstadoInfraccion anterior = infraccion.getEstado();
        if (
            anterior == EstadoInfraccion.NOTIFICADA &&
            !ReglasInfraccion.resolucionHabilitada(infraccion, reloj.instant())
        ) {
            throw new ConflictoException(
                CodigoError.PLAZO_DESCARGO_VIGENTE,
                "La empresa puede presentar el descargo hasta el " +
                    infraccion.getLimiteDescargo()
            );
        }
        ReglasInfraccion.transicionar(infraccion, destino);

        Usuario autor = caller();
        Resolucion resolucion = infraccionMapper.aResolucion(dto);
        resolucion.setFecha(LocalDate.ofInstant(reloj.instant(), ZONA));
        resolucion.setInfraccion(infraccion);
        resolucion.setAutor(autor);
        infraccion.setResolucion(resolucionRepositorio.insert(resolucion));

        actualizar(infraccion);
        auditoriaRepositorio.registrar(
            infraccion,
            destino == EstadoInfraccion.CONFIRMADA
                ? AccionInfraccion.CONFIRMACION
                : AccionInfraccion.DESESTIMACION,
            anterior,
            destino,
            autor,
            reloj.instant()
        );
        if (destino == EstadoInfraccion.CONFIRMADA) {
            colaMensajes.encolar(
                Topicos.INFRACCION_CONFIRMADA,
                infraccion.getEmpresa().getId().toString(),
                new InfraccionConfirmada(infraccion.getId()).aJson()
            );
        }
        return detalle(infraccion);
    }

    private DetalleInfraccionDto detalle(Infraccion infraccion) {
        Instant ahora = reloj.instant();
        boolean funcionario = contexto.isCallerInRole(Roles.FUNCIONARIO);
        List<AuditoriaInfraccion> auditoria = funcionario
            ? auditoriaRepositorio.deInfraccion(infraccion.getId())
            : List.of();
        return infraccionMapper.aDetalle(
            infraccion,
            auditoria,
            esEncargadoDe(infraccion) &&
                ReglasInfraccion.descargoAbierto(infraccion, ahora),
            funcionario &&
                ReglasInfraccion.resolucionHabilitada(infraccion, ahora)
        );
    }

    /** Update con bloqueo optimista: si otro la cambio antes, conflicto. */
    private void actualizar(Infraccion infraccion) {
        try {
            infraccionRepositorio.update(infraccion);
        } catch (
            OptimisticLockingFailureException
            | OptimisticLockException e
        ) {
            throw new ConflictoException(
                CodigoError.INFRACCION_MODIFICADA,
                "La infraccion " +
                    infraccion.getId() +
                    " fue modificada por otra operacion; vuelva a consultarla"
            );
        }
    }

    private Infraccion buscar(UUID id) {
        return infraccionRepositorio
            .conDetalle(id)
            .orElseThrow(() -> noEncontrada(id));
    }

    /**
     * Funcionarios, autoridades y administradores ven todas; encargados, las
     * de sus empresas. Al resto se le responde como si no existiera, para no revelar
     * que existe.
     */
    private Infraccion buscarVisible(UUID id) {
        Infraccion infraccion = buscar(id);
        if (!veTodas() && !esEncargadoDe(infraccion)) {
            throw noEncontrada(id);
        }
        return infraccion;
    }

    // El administrador las consulta desde la pista de auditoria y la
    // autoridad desde sus listados, solo para leer: no pueden presentar
    // descargos ni resolver
    private boolean veTodas() {
        return (
            contexto.isCallerInRole(Roles.FUNCIONARIO) ||
            contexto.isCallerInRole(Roles.AUTORIDAD) ||
            contexto.isCallerInRole(Roles.ADMINISTRADOR)
        );
    }

    private boolean esEncargadoDe(Infraccion infraccion) {
        return accesoEmpresa.esEncargadoDe(infraccion.getEmpresa().getId());
    }

    private void exigirFuncionario() {
        if (!contexto.isCallerInRole(Roles.FUNCIONARIO)) {
            throw new AccesoDenegadoException(
                CodigoError.OPERACION_NO_PERMITIDA,
                "Solo los funcionarios pueden fiscalizar infracciones"
            );
        }
    }

    private Usuario caller() {
        UUID usuarioId = UUID.fromString(
            contexto.getCallerPrincipal().getName()
        );
        return usuarioRepositorio
            .findById(usuarioId)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.USUARIO_NO_ENCONTRADO,
                    "Usuario no encontrado: " + usuarioId
                )
            );
    }

    /**
     * La empresa indicada o, si no se indico, la del vehiculo. Si se indican
     * las dos tienen que coincidir.
     */
    private Empresa empresaResponsable(
        NuevaInfraccion nueva,
        Vehiculo vehiculo
    ) {
        if (nueva.empresaId() == null) {
            return vehiculo.getEmpresa();
        }
        if (
            vehiculo != null &&
            !vehiculo.getEmpresa().getId().equals(nueva.empresaId())
        ) {
            throw new ValidacionNegocioException(
                CodigoError.DATOS_INVALIDOS,
                "El vehiculo " +
                    vehiculo.getId() +
                    " no es de la empresa " +
                    nueva.empresaId()
            );
        }
        return empresaRepositorio
            .findById(nueva.empresaId())
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.EMPRESA_NO_ENCONTRADA,
                    "Empresa no encontrada: " + nueva.empresaId()
                )
            );
    }

    private static void validar(NuevaInfraccion nueva) {
        if (nueva.tipo() == null) {
            throw datosInvalidos("Falta el tipo de infraccion");
        }
        if (nueva.empresaId() == null && nueva.vehiculoId() == null) {
            throw datosInvalidos("Falta la empresa o el vehiculo");
        }
        String clave = nueva.claveHecho();
        if (clave == null || clave.isBlank()) {
            throw datosInvalidos("Falta la clave del hecho");
        }
        if (clave.length() > LARGO_MAXIMO_CLAVE) {
            throw datosInvalidos(
                "La clave del hecho supera los " +
                    LARGO_MAXIMO_CLAVE +
                    " caracteres"
            );
        }
    }

    private static ValidacionNegocioException datosInvalidos(String mensaje) {
        return new ValidacionNegocioException(
            CodigoError.DATOS_INVALIDOS,
            mensaje
        );
    }

    private static RecursoNoEncontradoException noEncontrada(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.INFRACCION_NO_ENCONTRADA,
            "Infraccion no encontrada: " + id
        );
    }
}
