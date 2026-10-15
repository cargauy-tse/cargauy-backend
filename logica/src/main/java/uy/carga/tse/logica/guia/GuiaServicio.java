package uy.carga.tse.logica.guia;

import jakarta.annotation.Resource;
import jakarta.data.Order;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

@Stateless
public class GuiaServicio implements GuiaServicioLocal {

    // La fecha de la guia es local a Uruguay, no UTC
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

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

        Guia guia = guiaMapper.aEntidad(dto);
        guia.setEmpresa(empresa);
        asignar(guia, dto.vehiculoId(), dto.choferId());
        return guiaMapper.aDetalle(guiaRepositorio.insert(guia));
    }

    @Override
    public DetalleGuiaDto modificarGuia(UUID id, ModificarGuiaDto dto) {
        Guia guia = guiaRepositorio
            .conChofer(id)
            .filter(g -> accesoEmpresa.esEncargadoDe(g.getEmpresa().getId()))
            .orElseThrow(() -> guiaNoEncontrada(id));
        if (!modificable(guia)) {
            throw new ConflictoException(
                CodigoError.GUIA_NO_MODIFICABLE,
                "La guia ya no se puede modificar: su fecha ya paso o el" +
                    " viaje ya empezo"
            );
        }
        validarFechaYUbicaciones(
            dto.fecha(),
            dto.ubicacionOrigen(),
            dto.ubicacionDestino()
        );

        guiaMapper.actualizar(dto, guia);
        asignar(guia, dto.vehiculoId(), dto.choferId());
        return guiaMapper.aDetalle(guiaRepositorio.update(guia));
    }

    @Override
    public DetalleGuiaDto obtener(UUID id) {
        return guiaRepositorio
            .conChofer(id)
            .filter(this::puedeVer)
            .map(guiaMapper::aDetalle)
            .orElseThrow(() -> guiaNoEncontrada(id));
    }

    @Override
    public Page<ResumenGuiaDto> listarPorEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Order<Guia> orden = Persistencia.orden(sorts);
        Page<Guia> pagina;
        if (contexto.isCallerInRole(Roles.FUNCIONARIO)) {
            if (empresaRepositorio.findById(empresaId).isEmpty()) {
                throw empresaNoEncontrada(empresaId);
            }
            pagina = guiaRepositorio.porEmpresa(empresaId, pageRequest, orden);
        } else if (accesoEmpresa.esEncargadoDe(empresaId)) {
            pagina = guiaRepositorio.porEmpresa(empresaId, pageRequest, orden);
        } else if (
            contexto.isCallerInRole(Roles.CHOFER) &&
            choferRepositorio.deEmpresa(caller(), empresaId).isPresent()
        ) {
            pagina = guiaRepositorio.porEmpresaYChofer(
                empresaId,
                caller(),
                pageRequest,
                orden
            );
        } else {
            throw empresaNoEncontrada(empresaId);
        }
        return Persistencia.mapear(pagina, guiaMapper::aResumen);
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
     * Solo antes del viaje: la fecha no paso y no se registro el inicio (ni
     * se marco como no realizada).
     */
    private boolean modificable(Guia guia) {
        return (
            !guia.getFecha().isBefore(hoy()) &&
            (guia.getEstado() == EstadoGuia.INCOMPLETA ||
                guia.getEstado() == EstadoGuia.PENDIENTE)
        );
    }

    /**
     * Los funcionarios ven cualquier guia, los encargados las de sus empresas
     * y los choferes las que tienen asignadas.
     */
    private boolean puedeVer(Guia guia) {
        if (contexto.isCallerInRole(Roles.FUNCIONARIO)) {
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

    /**
     * Empresa del caller. Al que no es encargado de la empresa se le responde
     * como si no existiera, para no revelar que existe.
     */
    private Empresa empresaDelEncargado(UUID empresaId) {
        if (!accesoEmpresa.esEncargadoDe(empresaId)) {
            throw empresaNoEncontrada(empresaId);
        }
        return empresaRepositorio
            .findById(empresaId)
            .orElseThrow(() -> empresaNoEncontrada(empresaId));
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
        if (guia.getPesoCarga().compareTo(vehiculo.getCapacidad()) > 0) {
            throw new ValidacionNegocioException(
                CodigoError.CAPACIDAD_EXCEDIDA,
                "La carga excede la capacidad del vehiculo"
            );
        }
        LocalDate fecha = guia.getFecha();
        InspeccionTecnicaVehicular itv =
            vehiculo.getInspeccionTecnicaVehicular();
        boolean itvVigente =
            itv != null && !itv.getFechaVencimiento().isBefore(fecha);
        if (!itvVigente) {
            throw new ValidacionNegocioException(
                CodigoError.ITV_NO_VIGENTE,
                "El vehiculo no tiene ITV vigente para el " + fecha
            );
        }
        PermisoNacionalDeCirculacion pnc =
            vehiculo.getPermisoNacionalDeCirculacion();
        boolean pncVigente =
            pnc != null && !pnc.getFechaVencimiento().isBefore(fecha);
        if (!pncVigente) {
            throw new ValidacionNegocioException(
                CodigoError.PNC_NO_VIGENTE,
                "El vehiculo no tiene PNC vigente para el " + fecha
            );
        }
        return vehiculo;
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
