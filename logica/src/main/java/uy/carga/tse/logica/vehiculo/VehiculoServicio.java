package uy.carga.tse.logica.vehiculo;

import jakarta.annotation.Resource;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.FiltroPesajesParams;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajeVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajesVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarItvDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarPncDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.Busqueda;
import uy.carga.tse.logica.comun.Fechas;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.guia.AsignacionGuia;
import uy.carga.tse.logica.guia.GuiaMapper;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.pesaje.ConsultaPesajes;
import uy.carga.tse.logica.pesaje.SistemaBalanzas;
import uy.carga.tse.logica.usuario.ChoferRepositorio;

@Stateless
public class VehiculoServicio implements VehiculoServicioLocal {

    static final String TIPO_MIME_DOCUMENTO = "application/pdf";

    /** Largo maximo del rango de la consulta de pesajes. */
    static final int MAXIMO_DIAS_PESAJES = 366;

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    ItvRepositorio itvRepositorio;

    @Inject
    PncRepositorio pncRepositorio;

    @Inject
    ArchivoServicioLocal servicioArchivos;

    @Inject
    VehiculoMapper vehiculoMapper;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Inject
    ChoferRepositorio choferRepositorio;

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    GuiaMapper guiaMapper;

    @Inject
    SistemaBalanzas balanzas;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    @Override
    public DetalleVehiculoDto crearVehiculo(CrearVehiculoDto dto) {
        // Al encargado de otra empresa se le responde como si no existiera
        if (
            !esAdministracion() && !accesoEmpresa.esEncargadoDe(dto.empresaId())
        ) {
            throw new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada: " + dto.empresaId()
            );
        }
        Empresa empresa = empresaRepositorio
            .findById(dto.empresaId())
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.EMPRESA_NO_ENCONTRADA,
                    "Empresa no encontrada: " + dto.empresaId()
                )
            );
        AccesoEmpresa.exigirActiva(empresa);
        Vehiculo vehiculo = vehiculoMapper.aEntidad(dto);
        vehiculo.setMatricula(normalizar(vehiculo.getMatricula()));
        // La constraint unique sigue siendo la garantia ante altas concurrentes
        if (vehiculoRepositorio.existeMatricula(vehiculo.getMatricula())) {
            throw matriculaEnUso(vehiculo.getMatricula());
        }
        vehiculo.setEmpresa(empresa);
        // Recien creado no puede tener ITV ni PNC
        return vehiculoMapper.aDetalle(
            vehiculoRepositorio.insert(vehiculo),
            List.of(),
            Adjuntos.vacio()
        );
    }

    @Override
    public DetalleVehiculoDto modificarVehiculo(
        UUID id,
        ModificarVehiculoDto dto
    ) {
        Vehiculo vehiculo = buscar(id);
        exigirGestion(vehiculo);
        // Se chequea antes de tocar la entidad
        String matricula = normalizar(dto.matricula());
        if (vehiculoRepositorio.existeMatriculaEnOtro(matricula, id)) {
            throw matriculaEnUso(matricula);
        }
        vehiculoMapper.actualizar(dto, vehiculo);
        vehiculo.setMatricula(matricula);
        return detalle(vehiculoRepositorio.update(vehiculo));
    }

    @Override
    public void eliminarVehiculo(UUID id) {
        Vehiculo vehiculo = buscar(id);
        exigirEncargado(vehiculo);
        if (
            vehiculoRepositorio.tieneGuias(id) ||
            vehiculoRepositorio.tieneInfracciones(id)
        ) {
            throw new ConflictoException(
                CodigoError.VEHICULO_EN_USO,
                "El vehiculo tiene guias o infracciones asociadas: " + id
            );
        }
        // Los archivos se vinculan sin FK: hay que borrarlos a mano
        InspeccionTecnicaVehicular itv =
            vehiculo.getInspeccionTecnicaVehicular();
        if (itv != null) {
            servicioArchivos.eliminarTodos(itv);
            itvRepositorio.delete(itv);
        }
        PermisoNacionalDeCirculacion pnc =
            vehiculo.getPermisoNacionalDeCirculacion();
        if (pnc != null) {
            servicioArchivos.eliminarTodos(pnc);
            pncRepositorio.delete(pnc);
        }
        vehiculoRepositorio.delete(vehiculo);
    }

    @Override
    public DetalleVehiculoDto obtener(UUID id)
        throws RecursoNoEncontradoException {
        Vehiculo vehiculo = buscar(id);
        if (!puedeVer(vehiculo)) {
            throw noEncontrado(id);
        }
        return detalle(vehiculo);
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenVehiculoDto> listar(
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            vehiculoRepositorio.todos(pageRequest, Persistencia.orden(sorts)),
            vehiculoMapper::aResumen
        );
    }

    @Override
    public Page<ResumenVehiculoDto> listarPorEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return Persistencia.mapear(
            vehiculoRepositorio.porEmpresa(
                empresaId,
                patronBusqueda(search),
                pageRequest,
                Persistencia.orden(sorts)
            ),
            vehiculoMapper::aResumen
        );
    }

    @Override
    public PesajesVehiculoDto pesajes(FiltroPesajesParams filtro) {
        if (vacio(filtro.getMatricula())) {
            throw new ValidacionNegocioException(
                CodigoError.MATRICULA_REQUERIDA,
                "La matricula es obligatoria"
            );
        }
        LocalDate desde = fechaObligatoria(filtro.getDesde(), "desde");
        LocalDate hasta = fechaObligatoria(filtro.getHasta(), "hasta");
        if (desde.isAfter(hasta)) {
            throw new ValidacionNegocioException(
                CodigoError.RANGO_FECHAS_INVALIDO,
                "La fecha desde no puede ser posterior a la fecha hasta"
            );
        }
        if (desde.plusDays(MAXIMO_DIAS_PESAJES).isBefore(hasta)) {
            throw new ValidacionNegocioException(
                CodigoError.RANGO_FECHAS_INVALIDO,
                "El rango no puede ser de mas de " +
                    MAXIMO_DIAS_PESAJES +
                    " dias"
            );
        }
        String matricula = normalizar(filtro.getMatricula());
        // Al que no puede verlo se le responde como si no existiera
        Vehiculo vehiculo = vehiculoRepositorio
            .porMatricula(matricula)
            .filter(this::puedeVer)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.VEHICULO_NO_ENCONTRADO,
                    "Vehiculo no encontrado: " + matricula
                )
            );
        ConsultaPesajes consulta = balanzas.pesajesDe(
            vehiculo.getMatricula(),
            desde,
            hasta
        );
        return new PesajesVehiculoDto(
            vehiculo.getId(),
            vehiculo.getMatricula(),
            desde,
            hasta,
            consulta
                .pesajes()
                .stream()
                .map(p ->
                    new PesajeVehiculoDto(p.timestamp(), p.peso(), p.balanza())
                )
                .toList(),
            consulta.nodosSinRespuesta()
        );
    }

    private static LocalDate fechaObligatoria(String valor, String nombre) {
        if (vacio(valor)) {
            throw new ValidacionNegocioException(
                CodigoError.FECHA_INVALIDA,
                "La fecha " + nombre + " es obligatoria (yyyy-MM-dd)"
            );
        }
        return Fechas.parsear(valor);
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }

    /** Patron LIKE para buscar search dentro de la matricula. */
    static String patronBusqueda(String search) {
        return Busqueda.patron(search);
    }

    @Override
    public DetalleItvDto reemplazarItv(
        UUID vehiculoId,
        ReemplazarItvDto dto,
        ArchivoSubido subido
    ) {
        Vehiculo vehiculo = buscar(vehiculoId);
        exigirEncargado(vehiculo);

        InspeccionTecnicaVehicular itv =
            vehiculo.getInspeccionTecnicaVehicular();
        if (itv == null) {
            itv = new InspeccionTecnicaVehicular();
            itv.setVehiculo(vehiculo);
        }
        itv.setFechaVencimiento(Fechas.parsear(dto.getFechaVencimiento()));
        itv =
            itv.getId() == null
                ? itvRepositorio.insert(itv)
                : itvRepositorio.update(itv);

        Archivo archivo = reemplazarDocumento(
            itv,
            InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO,
            subido
        );
        return vehiculoMapper.aDetalleItv(
            itv,
            adjunto(itv, InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO, archivo)
        );
    }

    @Override
    public DetallePncDto reemplazarPnc(
        UUID vehiculoId,
        ReemplazarPncDto dto,
        ArchivoSubido subido
    ) {
        Vehiculo vehiculo = buscar(vehiculoId);
        exigirEncargado(vehiculo);

        PermisoNacionalDeCirculacion pnc =
            vehiculo.getPermisoNacionalDeCirculacion();
        if (pnc == null) {
            pnc = new PermisoNacionalDeCirculacion();
            pnc.setVehiculo(vehiculo);
        }
        pnc.setNumero(dto.getNumero().trim());
        pnc.setFechaVencimiento(Fechas.parsear(dto.getFechaVencimiento()));
        pnc =
            pnc.getId() == null
                ? pncRepositorio.insert(pnc)
                : pncRepositorio.update(pnc);

        Archivo archivo = reemplazarDocumento(
            pnc,
            PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO,
            subido
        );
        return vehiculoMapper.aDetallePnc(
            pnc,
            adjunto(pnc, PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO, archivo)
        );
    }

    /**
     * Reemplaza el archivo del documento. El tipo se detecta por el contenido
     * guardado. Si no es un PDF, el rollback borra el archivo nuevo y conserva
     * el anterior.
     */
    private Archivo reemplazarDocumento(
        EntidadBase documento,
        String adjunto,
        ArchivoSubido subido
    ) {
        Archivo archivo = servicioArchivos.reemplazar(
            documento,
            adjunto,
            subido
        );
        if (!TIPO_MIME_DOCUMENTO.equals(archivo.getTipoMime())) {
            throw new ValidacionNegocioException(
                CodigoError.ARCHIVO_NO_PDF,
                "El documento tiene que ser un PDF"
            );
        }
        return archivo;
    }

    /** Detalle del vehiculo con su ITV y PNC, si tiene. */
    private DetalleVehiculoDto detalle(Vehiculo vehiculo) {
        // ITV y PNC usan el mismo nombre de relacion: una sola consulta
        Adjuntos adjuntos = servicioArchivos.adjuntos(
            InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO,
            vehiculo.getInspeccionTecnicaVehicular(),
            vehiculo.getPermisoNacionalDeCirculacion()
        );
        return vehiculoMapper.aDetalle(vehiculo, guias(vehiculo), adjuntos);
    }

    /**
     * Guias del vehiculo, en cualquier estado, de la mas reciente a la mas
     * vieja. Los choferes no
     * las ven: solo pueden ver las guias que tienen asignadas.
     */
    private List<ResumenGuiaDto> guias(Vehiculo vehiculo) {
        if (contexto.isCallerInRole(Roles.CHOFER)) {
            return List.of();
        }
        List<Guia> guias = guiaRepositorio.deVehiculo(
            vehiculo.getId(),
            EstadoGuia.TODAS
        );
        if (guias.isEmpty()) {
            return List.of();
        }
        Map<UUID, AsignacionGuia> porGuia = guiaRepositorio
            .asignaciones(guias.stream().map(Guia::getId).toList())
            .stream()
            .collect(
                Collectors.toMap(
                    AsignacionGuia::guiaId,
                    Function.identity(),
                    (a, b) -> a
                )
            );
        return guias
            .stream()
            .map(g -> guiaMapper.aResumen(g, porGuia.get(g.getId())))
            .toList();
    }

    /** El archivo recien subido, con su URL firmada. */
    private Adjuntos adjunto(
        EntidadBase documento,
        String adjunto,
        Archivo archivo
    ) {
        return Adjuntos.vacio().con(
            documento,
            adjunto,
            archivo,
            servicioArchivos.url(archivo)
        );
    }

    private Vehiculo buscar(UUID id) {
        return vehiculoRepositorio
            .findById(id)
            .orElseThrow(() -> noEncontrado(id));
    }

    /**
     * Solo los encargados de la empresa del vehiculo. Al resto se le responde
     * como si el vehiculo no existiera, para no revelar que existe ni de que
     * empresa es.
     */
    private void exigirEncargado(Vehiculo vehiculo) {
        if (!accesoEmpresa.esEncargadoDe(vehiculo.getEmpresa().getId())) {
            throw noEncontrado(vehiculo.getId());
        }
    }

    /** Administradores y autoridades, o los encargados de su empresa. */
    private void exigirGestion(Vehiculo vehiculo) {
        if (!esAdministracion()) {
            exigirEncargado(vehiculo);
        }
    }

    /**
     * Administradores, autoridades y funcionarios ven cualquier vehiculo;
     * encargados y choferes, los de las empresas que gestionan o para las que
     * trabajan.
     */
    private boolean puedeVer(Vehiculo vehiculo) {
        UUID empresaId = vehiculo.getEmpresa().getId();
        if (esAdministracion() || contexto.isCallerInRole(Roles.FUNCIONARIO)) {
            return true;
        }
        if (contexto.isCallerInRole(Roles.CHOFER)) {
            return choferRepositorio.deEmpresa(caller(), empresaId).isPresent();
        }
        return accesoEmpresa.esEncargadoDe(empresaId);
    }

    private boolean esAdministracion() {
        return (
            contexto.isCallerInRole(Roles.ADMINISTRADOR) ||
            contexto.isCallerInRole(Roles.AUTORIDAD)
        );
    }

    private UUID caller() {
        return UUID.fromString(contexto.getCallerPrincipal().getName());
    }

    private static RecursoNoEncontradoException noEncontrado(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.VEHICULO_NO_ENCONTRADO,
            "Vehiculo no encontrado: " + id
        );
    }

    private static ConflictoException matriculaEnUso(String matricula) {
        return new ConflictoException(
            CodigoError.MATRICULA_EN_USO,
            "Ya existe un vehiculo con la matricula " + matricula
        );
    }

    private static String normalizar(String matricula) {
        return matricula.trim().toUpperCase();
    }
}
