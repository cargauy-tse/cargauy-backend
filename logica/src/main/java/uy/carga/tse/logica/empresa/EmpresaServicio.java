package uy.carga.tse.logica.empresa;

import jakarta.annotation.Resource;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.datatypes.permiso.ReemplazarPermisoDto;
import uy.carga.tse.datatypes.permiso.ResultadoValidacionPermiso;
import uy.carga.tse.datatypes.permiso.ValidacionPermisoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.Busqueda;
import uy.carga.tse.logica.comun.Cedula;
import uy.carga.tse.logica.comun.Fechas;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

@Stateless
public class EmpresaServicio implements EmpresaServicioLocal {

    static final String TIPO_MIME_PERMISO = "application/pdf";

    /** Zona en la que se evalua la vigencia de los permisos. */
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    PermisoRepositorio permisoRepositorio;

    @Inject
    EncargadoEmpresaRepositorio encargadoRepositorio;

    @Inject
    ChoferRepositorio choferRepositorio;

    @Inject
    UsuarioServicioLocal usuarioServicio;

    @Inject
    ArchivoServicioLocal servicioArchivos;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Inject
    EmpresaMapper empresaMapper;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    /**
     * Caso de uso 3.4.8. Todo corre en una transaccion: si falla el alta del
     * encargado (PDI, menor de edad, etc.) no queda ni el usuario ni la
     * empresa.
     */
    @Override
    public DetalleEmpresaDto crearEmpresa(CrearEmpresaDto dto) {
        String ci = Cedula.normalizar(dto.ciEncargado());
        if (!Cedula.tieneFormatoValido(ci)) {
            throw new ValidacionNegocioException(
                CodigoError.CI_INVALIDA,
                "La cedula del encargado tiene que tener entre 6 y 8 digitos"
            );
        }
        Empresa empresa = empresaMapper.aEntidad(dto);
        empresa.setNumero(empresa.getNumero().trim());
        // La constraint unique sigue siendo la garantia ante altas concurrentes
        if (empresaRepositorio.existeNumero(empresa.getNumero())) {
            throw numeroEnUso(empresa.getNumero());
        }

        Empresa creada = empresaRepositorio.insert(empresa);
        usuarioServicio.agregarEncargado(ci, creada.getId());

        // Recien creada no puede tener permiso
        return empresaMapper.aDetalle(creada, Adjuntos.vacio());
    }

    /**
     * Los funcionarios modifican cualquier empresa; el encargado solo las
     * suyas y sin cambiar el rubro (la letra le permite actualizar nombre,
     * razon social, numero y direccion). Una empresa dada de baja no se
     * modifica.
     */
    @Override
    public DetalleEmpresaDto modificarEmpresa(
        UUID id,
        ModificarEmpresaDto dto
    ) {
        Empresa empresa = buscar(id);
        boolean encargado = esEncargado();
        if (encargado) {
            exigirEncargado(empresa);
        }
        AccesoEmpresa.exigirActiva(empresa);
        if (
            encargado &&
            EmpresaMapper.parsearRubro(dto.rubro()) != empresa.getRubro()
        ) {
            throw new AccesoDenegadoException(
                CodigoError.OPERACION_NO_PERMITIDA,
                "El encargado no puede cambiar el rubro de la empresa"
            );
        }
        String numero = dto.numero().trim();
        if (empresaRepositorio.existeNumeroEnOtra(numero, id)) {
            throw numeroEnUso(numero);
        }
        empresaMapper.actualizar(dto, empresa);
        empresa.setNumero(numero);
        return detalle(empresaRepositorio.update(empresa));
    }

    /**
     * Baja logica: se conservan la empresa, su permiso, vehiculos, guias e
     * infracciones (la pista de auditoria no puede perderse). Es idempotente:
     * si ya estaba de baja conserva la fecha original.
     */
    @Override
    public void eliminarEmpresa(UUID id) {
        Empresa empresa = buscar(id);
        if (!empresa.estaDeBaja()) {
            empresa.setFechaBaja(Instant.now(reloj));
            empresaRepositorio.update(empresa);
        }
    }

    /**
     * Funcionarios y autoridades ven cualquier empresa; el encargado solo las
     * suyas (a las demas se responde como si no existieran).
     */
    @Override
    public DetalleEmpresaDto obtener(UUID id)
        throws RecursoNoEncontradoException {
        Empresa empresa = buscar(id);
        if (esEncargado()) {
            exigirEncargado(empresa);
        }
        return detalle(empresa);
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenEmpresaDto> listar(
        String search,
        List<String> rubros,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        return Persistencia.mapear(
            empresaRepositorio.todas(
                parsearRubros(rubros),
                Busqueda.patron(search),
                pageRequest,
                Persistencia.orden(sorts)
            ),
            empresaMapper::aResumen
        );
    }

    /** Rubros del filtro del listado; todos si no se pide ninguno. */
    static Set<Rubro> parsearRubros(List<String> valores) {
        Set<Rubro> rubros = EnumSet.noneOf(Rubro.class);
        if (valores != null) {
            for (String valor : valores) {
                if (valor != null && !valor.isBlank()) {
                    rubros.add(EmpresaMapper.parsearRubro(valor));
                }
            }
        }
        return rubros.isEmpty() ? EnumSet.allOf(Rubro.class) : rubros;
    }

    @Override
    public List<ResumenEmpresaDto> listarTodas(boolean soloActivas) {
        return empresaRepositorio
            .sinPaginar(soloActivas)
            .stream()
            .map(empresaMapper::aResumen)
            .toList();
    }

    @Override
    public List<ResumenEmpresaDto> listarMias() {
        UUID usuarioId = UUID.fromString(
            contexto.getCallerPrincipal().getName()
        );
        List<Empresa> empresas = contexto.isCallerInRole(Roles.CHOFER)
            ? choferRepositorio.empresasDe(usuarioId)
            : encargadoRepositorio.empresasDe(usuarioId);
        return empresas.stream().map(empresaMapper::aResumen).toList();
    }

    @Override
    public DetallePermisoDto reemplazarPermiso(
        UUID empresaId,
        ReemplazarPermisoDto dto,
        ArchivoSubido subido
    ) {
        Empresa empresa = buscar(empresaId);
        exigirEncargado(empresa);
        AccesoEmpresa.exigirActiva(empresa);

        Permiso permiso = empresa.getPermiso();
        if (permiso == null) {
            permiso = new Permiso();
            permiso.setEmpresa(empresa);
        }
        permiso.setCodigoValidacion(dto.getCodigoValidacion());
        permiso.setFechaVencimiento(Fechas.parsear(dto.getFechaVencimiento()));
        permiso =
            permiso.getId() == null
                ? permisoRepositorio.insert(permiso)
                : permisoRepositorio.update(permiso);

        // El tipo se detecta por el contenido guardado. Si no es un PDF, el
        // rollback borra el archivo nuevo y conserva el anterior
        Archivo archivo = servicioArchivos.reemplazar(
            permiso,
            Permiso.ADJUNTO_ARCHIVO,
            subido
        );
        if (!TIPO_MIME_PERMISO.equals(archivo.getTipoMime())) {
            throw new ValidacionNegocioException(
                CodigoError.PERMISO_NO_PDF,
                "El permiso tiene que ser un PDF"
            );
        }
        return empresaMapper.aDetallePermiso(
            permiso,
            Adjuntos.vacio().con(
                permiso,
                Permiso.ADJUNTO_ARCHIVO,
                archivo,
                servicioArchivos.url(archivo)
            )
        );
    }

    @Override
    public ValidacionPermisoDto validarPermiso(String numero, String codigo) {
        LocalDate hoy = LocalDate.now(reloj.withZone(ZONA));
        Empresa empresa = empresaRepositorio
            .porNumero(numero.trim())
            .orElse(null);
        Permiso permiso = empresa == null ? null : empresa.getPermiso();
        if (
            permiso == null ||
            !codigoCoincide(permiso.getCodigoValidacion(), codigo)
        ) {
            return ValidacionPermisoDto.noEncontrado(hoy);
        }

        ResultadoValidacionPermiso resultado;
        if (empresa.estaDeBaja()) {
            resultado = ResultadoValidacionPermiso.EMPRESA_DADA_DE_BAJA;
        } else if (permiso.getFechaVencimiento().isBefore(hoy)) {
            resultado = ResultadoValidacionPermiso.VENCIDO;
        } else {
            resultado = ResultadoValidacionPermiso.VIGENTE;
        }
        return new ValidacionPermisoDto(
            resultado,
            empresa.getNombre(),
            empresa.getNumero(),
            empresa.getRubro().name(),
            permiso.getFechaVencimiento(),
            hoy
        );
    }

    /**
     * Sin distinguir mayusculas ni espacios en los extremos (se copia a mano
     * del permiso). La comparacion es de tiempo constante para no dar pistas
     * del codigo por el tiempo de respuesta.
     */
    static boolean codigoCoincide(String esperado, String ingresado) {
        if (esperado == null || ingresado == null) {
            return false;
        }
        return MessageDigest.isEqual(
            normalizarCodigo(esperado),
            normalizarCodigo(ingresado)
        );
    }

    private static byte[] normalizarCodigo(String codigo) {
        return codigo
            .strip()
            .toUpperCase(Locale.ROOT)
            .getBytes(StandardCharsets.UTF_8);
    }

    /** Detalle de la empresa con su permiso, si tiene. */
    private DetalleEmpresaDto detalle(Empresa empresa) {
        return empresaMapper.aDetalle(
            empresa,
            servicioArchivos.adjuntos(
                Permiso.ADJUNTO_ARCHIVO,
                empresa.getPermiso()
            )
        );
    }

    private Empresa buscar(UUID id) {
        return empresaRepositorio
            .findById(id)
            .orElseThrow(() -> noEncontrada(id));
    }

    /**
     * Solo los encargados de la empresa. Al resto se le responde como si la
     * empresa no existiera, para no revelar que existe.
     */
    private void exigirEncargado(Empresa empresa) {
        if (!accesoEmpresa.esEncargadoDe(empresa.getId())) {
            throw noEncontrada(empresa.getId());
        }
    }

    private boolean esEncargado() {
        return contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA);
    }

    private static ConflictoException numeroEnUso(String numero) {
        return new ConflictoException(
            CodigoError.NUMERO_EMPRESA_EN_USO,
            "Ya existe una empresa con el numero " + numero
        );
    }

    private static RecursoNoEncontradoException noEncontrada(UUID id) {
        return new RecursoNoEncontradoException(
            CodigoError.EMPRESA_NO_ENCONTRADA,
            "Empresa no encontrada: " + id
        );
    }
}
