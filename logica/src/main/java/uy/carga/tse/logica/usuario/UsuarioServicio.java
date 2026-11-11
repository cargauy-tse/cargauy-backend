package uy.carga.tse.logica.usuario;

import jakarta.annotation.Resource;
import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import uy.carga.tse.datatypes.chofer.DetalleChoferDto;
import uy.carga.tse.datatypes.chofer.ResumenChoferDto;
import uy.carga.tse.datatypes.encargado.DetalleEncargadoDto;
import uy.carga.tse.datatypes.encargado.ResumenEncargadoDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.AsignarRolDto;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.EstadoUsuario;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.Administrador;
import uy.carga.tse.entidades.Autoridad;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EncargadoEmpresa;
import uy.carga.tse.entidades.Funcionario;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.autenticacion.HashContrasenia;
import uy.carga.tse.logica.autenticacion.RolesUsuario;
import uy.carga.tse.logica.autenticacion.gubuy.PersonasPdi;
import uy.carga.tse.logica.comun.Cedula;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.guia.AsignacionGuia;
import uy.carga.tse.logica.guia.GuiaMapper;
import uy.carga.tse.logica.guia.GuiaRepositorio;

@Stateless
public class UsuarioServicio implements UsuarioServicioLocal {

    /** Valor de los filtros de estado y rol que no restringe. */
    private static final String TODOS = "TODOS";

    /** Roles de los usuarios internos: los unicos que lleva su alta manual. */
    private static final Set<Rol> ROLES_INTERNOS = EnumSet.of(
        Rol.ADMINISTRADOR,
        Rol.AUTORIDAD
    );

    @Inject
    UsuarioRepositorio usuarioRepositorio;

    @Inject
    AdministradorRepositorio administradorRepositorio;

    @Inject
    AutoridadRepositorio autoridadRepositorio;

    @Inject
    ChoferRepositorio choferRepositorio;

    @Inject
    EncargadoEmpresaRepositorio encargadoEmpresaRepositorio;

    @Inject
    FuncionarioRepositorio funcionarioRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    GuiaRepositorio guiaRepositorio;

    @Inject
    GuiaMapper guiaMapper;

    @Inject
    HashContrasenia hashContrasenia;

    @Inject
    RolesUsuario roles;

    @Inject
    UsuarioMapper usuarioMapper;

    @Inject
    PersonasPdi pdi;

    @Inject
    AccesoEmpresa accesoEmpresa;

    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Override
    public DetalleUsuarioDto crearUsuarioInterno(CrearUsuarioDto dto) {
        Set<Rol> rolesPedidos = usuarioMapper.aRoles(dto);
        if (!ROLES_INTERNOS.containsAll(rolesPedidos)) {
            throw new ValidacionNegocioException(
                CodigoError.ROL_INVALIDO,
                "Solo se pueden crear usuarios internos con los roles " +
                    ROLES_INTERNOS
            );
        }
        boolean requiereContrasenia =
            rolesPedidos.contains(Rol.ADMINISTRADOR) ||
            rolesPedidos.contains(Rol.AUTORIDAD);
        boolean hayContrasenia =
            dto.contrasenia() != null && !dto.contrasenia().isBlank();
        if (requiereContrasenia && !hayContrasenia) {
            throw new ValidacionNegocioException(
                CodigoError.CONTRASENIA_REQUERIDA,
                "Los roles ADMINISTRADOR y AUTORIDAD requieren contrasenia"
            );
        }
        if (!requiereContrasenia && hayContrasenia) {
            throw new ValidacionNegocioException(
                CodigoError.CONTRASENIA_NO_PERMITIDA,
                "Solo los roles ADMINISTRADOR y AUTORIDAD llevan contrasenia"
            );
        }
        Usuario usuario = usuarioMapper.aEntidad(dto);
        if (requiereContrasenia) {
            usuario.setContrasenia(
                hashContrasenia.hashear(dto.contrasenia().toCharArray())
            );
        }
        Usuario creado = insertar(usuario);
        rolesPedidos.forEach(rol -> asignarRol(creado, rol));
        return usuarioMapper.aDetalle(creado, rolesPedidos);
    }

    @Override
    public UUID registrarCiudadano(NuevoUsuario datos) {
        // sin contrasenia: se autentica solo con gub.uy (migracion V3)
        return insertar(usuarioMapper.aEntidad(datos)).getId();
    }

    @Override
    public DetalleUsuarioDto agregarFuncionario(String ci) {
        Usuario usuario = nuevoUsuarioGubUy(ci);
        asignarRol(usuario, Rol.FUNCIONARIO);
        return detalle(usuario);
    }

    @Override
    public DetalleUsuarioDto agregarEncargado(String ci, UUID empresaId) {
        String cedula = cedulaValida(ci);
        Optional<Usuario> existente = usuarioRepositorio.porCi(cedula);
        if (existente.isPresent()) {
            asociarEncargado(existente.get(), empresaId);
            return detalle(existente.get());
        }
        exigirEmpresaAsignable(empresaId);
        Usuario usuario = registrarDesdePdi(cedula);
        EncargadoEmpresa encargado = nuevoEncargado(usuario);
        encargadoEmpresaRepositorio.asociar(encargado.getId(), empresaId);
        return detalle(usuario);
    }

    @Override
    public DetalleUsuarioDto agregarChofer(String ci, UUID empresaId) {
        String cedula = cedulaValida(ci);
        Optional<Usuario> existente = usuarioRepositorio.porCi(cedula);
        if (existente.isPresent()) {
            asociarChofer(existente.get(), empresaId);
            return detalle(existente.get());
        }
        exigirEmpresaAsignable(empresaId);
        Usuario usuario = registrarDesdePdi(cedula);
        Chofer chofer = nuevoChofer(usuario);
        choferRepositorio.asociar(chofer.getId(), empresaId);
        return detalle(usuario);
    }

    @Override
    public DetalleUsuarioDto asignarRol(UUID usuarioId, AsignarRolDto dto) {
        Usuario usuario = buscar(usuarioId);
        Rol rol = RolesUsuario.parsear(dto.rol());
        boolean deEmpresa = rol == Rol.CHOFER || rol == Rol.ENCARGADO_EMPRESA;
        if (deEmpresa && dto.empresaId() == null) {
            throw new ValidacionNegocioException(
                CodigoError.EMPRESA_REQUERIDA,
                "Los roles CHOFER y ENCARGADO_EMPRESA requieren empresa"
            );
        }
        if (!deEmpresa && dto.empresaId() != null) {
            throw new ValidacionNegocioException(
                CodigoError.EMPRESA_NO_PERMITIDA,
                "Solo los roles CHOFER y ENCARGADO_EMPRESA llevan empresa"
            );
        }
        boolean conContrasenia =
            rol == Rol.ADMINISTRADOR || rol == Rol.AUTORIDAD;
        boolean hayContrasenia =
            dto.contrasenia() != null && !dto.contrasenia().isBlank();
        boolean requiereContrasenia =
            conContrasenia && usuario.getContrasenia() == null;
        if (requiereContrasenia && !hayContrasenia) {
            throw new ValidacionNegocioException(
                CodigoError.CONTRASENIA_REQUERIDA,
                "El usuario no tiene contrasenia y el rol " +
                    rol +
                    " la requiere"
            );
        }
        if (!requiereContrasenia && hayContrasenia) {
            throw new ValidacionNegocioException(
                CodigoError.CONTRASENIA_NO_PERMITIDA,
                "Solo se indica contrasenia al asignar ADMINISTRADOR o " +
                    "AUTORIDAD a un usuario que no tiene"
            );
        }
        switch (rol) {
            case CHOFER -> asociarChofer(usuario, dto.empresaId());
            case ENCARGADO_EMPRESA -> asociarEncargado(
                usuario,
                dto.empresaId()
            );
            default -> {
                if (roles.tiene(usuario, rol)) {
                    throw yaTieneRol(rol);
                }
                if (requiereContrasenia) {
                    usuario.setContrasenia(
                        hashContrasenia.hashear(dto.contrasenia().toCharArray())
                    );
                    usuario = usuarioRepositorio.update(usuario);
                }
                asignarRol(usuario, rol);
            }
        }
        return detalle(usuario);
    }

    /** Lo asocia a la empresa, creando el rol si todavia no es chofer. */
    private void asociarChofer(Usuario usuario, UUID empresaId) {
        exigirEmpresaAsignable(empresaId);
        Chofer chofer = choferRepositorio.porUsuario(usuario).orElse(null);
        if (chofer == null) {
            chofer = nuevoChofer(usuario);
        } else if (
            choferRepositorio.deEmpresa(usuario.getId(), empresaId).isPresent()
        ) {
            throw yaTieneRol(Rol.CHOFER);
        }
        choferRepositorio.asociar(chofer.getId(), empresaId);
    }

    /** Lo asocia a la empresa, creando el rol si todavia no es encargado. */
    private void asociarEncargado(Usuario usuario, UUID empresaId) {
        exigirEmpresaAsignable(empresaId);
        EncargadoEmpresa encargado = encargadoEmpresaRepositorio
            .porUsuario(usuario)
            .orElse(null);
        if (encargado == null) {
            encargado = nuevoEncargado(usuario);
        } else if (
            encargadoEmpresaRepositorio.gestiona(usuario.getId(), empresaId)
        ) {
            throw yaTieneRol(Rol.ENCARGADO_EMPRESA);
        }
        encargadoEmpresaRepositorio.asociar(encargado.getId(), empresaId);
    }

    private static ConflictoException yaTieneRol(Rol rol) {
        return new ConflictoException(
            CodigoError.YA_TIENE_ROL,
            "El usuario ya tiene el rol " + rol
        );
    }

    /**
     * Registra a la persona de la cedula con los datos de la PDI. Rechaza una
     * cedula que ya tiene usuario.
     */
    private Usuario nuevoUsuarioGubUy(String ci) {
        String cedula = cedulaValida(ci);
        if (usuarioRepositorio.porCi(cedula).isPresent()) {
            throw new ConflictoException(
                CodigoError.CI_EN_USO,
                "Ya existe un usuario con esa cedula"
            );
        }
        return registrarDesdePdi(cedula);
    }

    /** La cedula normalizada, o CI_INVALIDA si no tiene entre 6 y 8 digitos. */
    private static String cedulaValida(String ci) {
        String cedula = Cedula.normalizar(ci);
        if (!Cedula.tieneFormatoValido(cedula)) {
            throw new ValidacionNegocioException(
                CodigoError.CI_INVALIDA,
                "La cedula tiene que tener entre 6 y 8 digitos"
            );
        }
        return cedula;
    }

    private void exigirEmpresaAsignable(UUID empresaId) {
        Empresa empresa = empresaRepositorio
            .findById(empresaId)
            .filter(
                e ->
                    !contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA) ||
                    accesoEmpresa.esEncargadoDe(empresaId)
            )
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.EMPRESA_NO_ENCONTRADA,
                    "Empresa no encontrada: " + empresaId
                )
            );
        AccesoEmpresa.exigirActiva(empresa);
    }

    @Override
    public void completarEmail(UUID usuarioId, String email) {
        Usuario usuario = buscar(usuarioId);
        if (usuario.getEmail() != null) {
            return;
        }
        String normalizado = usuarioMapper.email(email);
        verificarUnicos(usuario.getCi(), normalizado, usuarioId);
        usuario.setEmail(normalizado);
        usuarioRepositorio.update(usuario);
    }

    /**
     * Paso 5.b: la persona no esta registrada. La PDI da los datos que exige
     * Usuario y la fecha de nacimiento para verificar que es mayor de edad.
     * Se llama con la cedula ya normalizada.
     */
    private Usuario registrarDesdePdi(String ci) {
        PersonasPdi.DatosPersona persona = pdi
            .obtener(ci)
            .orElseThrow(() ->
                new ValidacionNegocioException(
                    CodigoError.PERSONA_NO_ENCONTRADA,
                    "La PDI no tiene registrada la cedula"
                )
            );
        if (!persona.esMayorDeEdad(LocalDate.now(reloj))) {
            throw new ValidacionNegocioException(
                CodigoError.MENOR_DE_EDAD,
                "La persona tiene que ser mayor de edad"
            );
        }
        // sin correo: lo informa gub.uy en su primer ingreso
        return insertar(
            usuarioMapper.aEntidad(
                new NuevoUsuario(
                    ci,
                    persona.nombre(),
                    persona.apellido(),
                    null,
                    persona.fechaNacimiento()
                )
            )
        );
    }

    @Override
    public DetalleUsuarioDto modificarUsuario(
        UUID id,
        ModificarUsuarioDto dto
    ) {
        Usuario usuario = buscar(id);
        // Sin persistence context (StatelessSession): cambiarlo antes de
        // validar no llega a la base si la validacion falla
        usuarioMapper.actualizar(dto, usuario);
        verificarUnicos(usuario.getCi(), usuario.getEmail(), id);
        return detalle(usuarioRepositorio.update(usuario));
    }

    @Override
    public DetalleUsuarioDto darDeBaja(UUID id) {
        if (id.toString().equals(contexto.getCallerPrincipal().getName())) {
            throw new ValidacionNegocioException(
                CodigoError.AUTO_BAJA_NO_PERMITIDA,
                "Un administrador no puede darse de baja a si mismo"
            );
        }
        Usuario usuario = buscar(id);
        if (!usuario.estaDeBaja()) {
            usuario.setFechaBaja(Instant.now(reloj));
            usuario = usuarioRepositorio.update(usuario);
        }
        return detalle(usuario);
    }

    @Override
    public DetalleUsuarioDto darDeAlta(UUID id) {
        Usuario usuario = buscar(id);
        if (usuario.estaDeBaja()) {
            usuario.setFechaBaja(null);
            usuario = usuarioRepositorio.update(usuario);
        }
        return detalle(usuario);
    }

    @Override
    public DetalleUsuarioDto obtener(UUID id)
        throws RecursoNoEncontradoException {
        return detalle(buscar(id));
    }

    @Override
    public DetalleUsuarioDto obtenerPerfil() {
        // el principal del token es el UUID del usuario (MecanismoJwt)
        return detalle(
            buscar(UUID.fromString(contexto.getCallerPrincipal().getName()))
        );
    }

    /** Listado paginado. La pagina empieza en 1. */
    @Override
    public Page<ResumenUsuarioDto> listar(
        String search,
        EstadoUsuario estado,
        Rol rol,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Page<Usuario> pagina = usuarioRepositorio.filtrar(
            patronBusqueda(search),
            estado == null ? TODOS : estado.name(),
            rol == null ? TODOS : rol.name(),
            pageRequest,
            Persistencia.orden(sorts)
        );
        // roles de toda la pagina en una consulta por tipo de rol
        Map<UUID, Set<Rol>> rolesPorUsuario = roles.de(
            pagina.content().stream().map(Usuario::getId).toList()
        );
        return Persistencia.mapear(pagina, u ->
            usuarioMapper.aResumen(u, rolesPorUsuario.get(u.getId()))
        );
    }

    @Override
    public Page<ResumenChoferDto> listarChoferesDeEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return Persistencia.mapear(
            usuarioRepositorio.choferesDeEmpresa(
                empresaId,
                patronBusqueda(search),
                pageRequest,
                Persistencia.orden(sorts)
            ),
            usuarioMapper::aResumenChofer
        );
    }

    @Override
    public Page<ResumenEncargadoDto> listarEncargadosDeEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return Persistencia.mapear(
            usuarioRepositorio.encargadosDeEmpresa(
                empresaId,
                patronBusqueda(search),
                pageRequest,
                Persistencia.orden(sorts)
            ),
            usuarioMapper::aResumenEncargado
        );
    }

    @Override
    public DetalleChoferDto obtenerChoferDeEmpresa(
        UUID empresaId,
        UUID choferId
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return usuarioRepositorio
            .choferDeEmpresa(empresaId, choferId)
            .map(usuario -> {
                List<Guia> guias = guiaRepositorio.deChoferEnEmpresa(
                    choferId,
                    empresaId,
                    EstadoGuia.TODAS
                );
                Map<UUID, AsignacionGuia> porGuia = asignaciones(guias);
                return usuarioMapper.aDetalleChofer(
                    usuario,
                    guias
                        .stream()
                        .map(g ->
                            guiaMapper.aResumen(g, porGuia.get(g.getId()))
                        )
                        .toList()
                );
            })
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CHOFER_NO_ENCONTRADO,
                    "Chofer no encontrado en la empresa: " + choferId
                )
            );
    }

    @Override
    public DetalleEncargadoDto obtenerEncargadoDeEmpresa(
        UUID empresaId,
        UUID encargadoId
    ) {
        accesoEmpresa.exigirAcceso(empresaId);
        return usuarioRepositorio
            .encargadoDeEmpresa(empresaId, encargadoId)
            .map(usuarioMapper::aDetalleEncargado)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.ENCARGADO_NO_ENCONTRADO,
                    "Encargado no encontrado en la empresa: " + encargadoId
                )
            );
    }

    /**
     * Patron LIKE (en minusculas y sin tildes) para buscar search dentro de
     * la cedula, el nombre y el apellido. Escapa los comodines del usuario
     * con '\\'.
     */
    static String patronBusqueda(String search) {
        if (search == null || search.isBlank()) {
            return "%";
        }
        String normalizado = Normalizer.normalize(
            search.strip(),
            Normalizer.Form.NFD
        )
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
        return "%" + normalizado + "%";
    }

    private Usuario insertar(Usuario usuario) {
        verificarUnicos(usuario.getCi(), usuario.getEmail(), null);
        return usuarioRepositorio.insert(usuario);
    }

    /**
     * Rechaza una cedula o un correo que ya usa otro usuario. La constraint
     * unique de la base sigue siendo la garantia ante escrituras concurrentes.
     *
     * @param email   null si el usuario todavia no tiene correo
     * @param excluir usuario que se esta modificando; null en un alta
     */
    private void verificarUnicos(String ci, String email, UUID excluir) {
        if (usadoPorOtro(usuarioRepositorio.porCi(ci), excluir)) {
            throw new ConflictoException(
                CodigoError.CI_EN_USO,
                "Ya existe un usuario con esa cedula"
            );
        }
        if (
            email != null &&
            usadoPorOtro(usuarioRepositorio.porEmail(email), excluir)
        ) {
            throw new ConflictoException(
                CodigoError.EMAIL_EN_USO,
                "Ya existe un usuario con ese correo electronico"
            );
        }
    }

    private static boolean usadoPorOtro(
        Optional<Usuario> existente,
        UUID excluir
    ) {
        return existente.filter(u -> !u.getId().equals(excluir)).isPresent();
    }

    private void asignarRol(Usuario usuario, Rol rol) {
        switch (rol) {
            case ADMINISTRADOR -> {
                Administrador r = new Administrador();
                r.setUsuario(usuario);
                administradorRepositorio.insert(r);
            }
            case AUTORIDAD -> {
                Autoridad r = new Autoridad();
                r.setUsuario(usuario);
                autoridadRepositorio.insert(r);
            }
            // Se asignan junto con su empresa (nuevoChofer / nuevoEncargado),
            // nunca por aca
            case CHOFER, ENCARGADO_EMPRESA -> throw new IllegalStateException(
                "El rol " + rol + " se asigna con su empresa"
            );
            case FUNCIONARIO -> {
                Funcionario r = new Funcionario();
                r.setUsuario(usuario);
                funcionarioRepositorio.insert(r);
            }
        }
    }

    private Chofer nuevoChofer(Usuario usuario) {
        Chofer chofer = new Chofer();
        chofer.setUsuario(usuario);
        return choferRepositorio.insert(chofer);
    }

    private EncargadoEmpresa nuevoEncargado(Usuario usuario) {
        EncargadoEmpresa encargado = new EncargadoEmpresa();
        encargado.setUsuario(usuario);
        return encargadoEmpresaRepositorio.insert(encargado);
    }

    private DetalleUsuarioDto detalle(Usuario usuario) {
        return usuarioMapper.aDetalle(usuario, roles.de(usuario));
    }

    private Usuario buscar(UUID id) {
        return usuarioRepositorio
            .findById(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.USUARIO_NO_ENCONTRADO,
                    "Usuario no encontrado: " + id
                )
            );
    }

    /** Matricula y nombre del chofer de cada guia, por id de guia. */
    private Map<UUID, AsignacionGuia> asignaciones(List<Guia> guias) {
        if (guias.isEmpty()) {
            return Map.of();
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
}
