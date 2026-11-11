package uy.carga.tse.logica.usuario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import jakarta.ejb.SessionContext;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.autenticacion.HashContrasenia;
import uy.carga.tse.logica.autenticacion.RolesUsuario;
import uy.carga.tse.logica.autenticacion.gubuy.PersonasPdi;
import uy.carga.tse.logica.autenticacion.gubuy.PersonasPdi.DatosPersona;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.guia.AsignacionGuia;
import uy.carga.tse.logica.guia.GuiaMapperImpl;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal.NuevoUsuario;

class UsuarioServicioTest {

    private static final LocalDate HOY = LocalDate.of(2026, 10, 18);

    private static final LocalDate NACIMIENTO = LocalDate.of(1990, 5, 1);
    private static final NuevoUsuario CIUDADANO = new NuevoUsuario(
        "1.234.567-8",
        "Ana",
        "Perez",
        " ana@example.uy ",
        NACIMIENTO
    );
    private static final CrearUsuarioDto INTERNO = new CrearUsuarioDto(
        "87654321",
        "Juan",
        "Gomez",
        "juan@example.uy",
        NACIMIENTO,
        "contrasenia-segura",
        List.of("administrador")
    );

    private final UsuarioServicio servicio = new UsuarioServicio();
    private final Empresa empresa = conId(new Empresa());
    private final UUID EMPRESA_ID = empresa.getId();

    @BeforeEach
    void preparar() {
        servicio.usuarioRepositorio = mock(UsuarioRepositorio.class);
        servicio.administradorRepositorio = mock(
            AdministradorRepositorio.class
        );
        servicio.autoridadRepositorio = mock(AutoridadRepositorio.class);
        servicio.encargadoEmpresaRepositorio = mock(
            EncargadoEmpresaRepositorio.class
        );
        servicio.choferRepositorio = mock(ChoferRepositorio.class);
        servicio.funcionarioRepositorio = mock(FuncionarioRepositorio.class);
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.guiaRepositorio = mock(GuiaRepositorio.class);
        servicio.guiaMapper = new GuiaMapperImpl();
        servicio.pdi = mock(PersonasPdi.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.reloj = Clock.fixed(
            HOY.atStartOfDay(ZoneOffset.UTC).toInstant(),
            ZoneOffset.UTC
        );
        servicio.hashContrasenia = mock(HashContrasenia.class);
        servicio.roles = mock(RolesUsuario.class);
        servicio.usuarioMapper = new UsuarioMapperImpl();
        servicio.contexto = mock(SessionContext.class);
        Principal admin = mock(Principal.class);
        when(admin.getName()).thenReturn(UUID.randomUUID().toString());
        when(servicio.contexto.getCallerPrincipal()).thenReturn(admin);

        when(servicio.usuarioRepositorio.porCi(anyString())).thenReturn(
            Optional.empty()
        );
        when(servicio.usuarioRepositorio.porEmail(anyString())).thenReturn(
            Optional.empty()
        );
        when(servicio.usuarioRepositorio.insert(any(Usuario.class))).thenAnswer(
            i -> conId(i.getArgument(0))
        );
        when(servicio.empresaRepositorio.findById(EMPRESA_ID)).thenReturn(
            Optional.of(empresa)
        );
        when(servicio.choferRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.hashContrasenia.hashear(any())).thenReturn("hash");
        when(servicio.encargadoEmpresaRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
    }

    @Test
    void listarChoferesDeEmpresaExigeAcceso() {
        UUID empresaId = UUID.randomUUID();
        doThrow(
            new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada"
            )
        )
            .when(servicio.accesoEmpresa)
            .exigirAcceso(empresaId);

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.listarChoferesDeEmpresa(
                empresaId,
                null,
                PageRequest.ofPage(1),
                List.of()
            )
        );
        verifyNoInteractions(servicio.usuarioRepositorio);
    }

    @Test
    void obtenerChoferDeEmpresaExigeAcceso() {
        UUID empresaId = UUID.randomUUID();
        doThrow(
            new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada"
            )
        )
            .when(servicio.accesoEmpresa)
            .exigirAcceso(empresaId);

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.obtenerChoferDeEmpresa(empresaId, UUID.randomUUID())
        );
        verifyNoInteractions(servicio.usuarioRepositorio);
    }

    @Test
    void obtenerChoferDeEmpresaDevuelveElDetalle() {
        Usuario usuario = conId(new Usuario());
        usuario.setCi("12345678");
        usuario.setNombre("Ana");
        usuario.setApellido("Perez");
        usuario.setEmail("ana@example.uy");
        usuario.setFechaNacimiento(NACIMIENTO);
        when(
            servicio.usuarioRepositorio.choferDeEmpresa(
                EMPRESA_ID,
                usuario.getId()
            )
        ).thenReturn(Optional.of(usuario));
        Chofer chofer = conId(new Chofer());
        chofer.setUsuario(usuario);
        Guia guia = conId(new Guia());
        guia.setEmpresa(empresa);
        guia.setChofer(chofer);
        guia.setFecha(NACIMIENTO);
        guia.setEstado(EstadoGuia.PENDIENTE);
        guia.setRubroCliente(Rubro.values()[0]);
        guia.setTipoCarga(TipoCarga.values()[0]);
        when(
            servicio.guiaRepositorio.deChoferEnEmpresa(
                usuario.getId(),
                EMPRESA_ID,
                EstadoGuia.TODAS
            )
        ).thenReturn(List.of(guia));

        DetalleChoferDto detalle = servicio.obtenerChoferDeEmpresa(
            EMPRESA_ID,
            usuario.getId()
        );

        assertEquals(usuario.getId(), detalle.id());
        assertEquals("12345678", detalle.ci());
        assertEquals("ana@example.uy", detalle.email());
        assertEquals(NACIMIENTO, detalle.fechaNacimiento());
        assertEquals(1, detalle.guias().size());
        assertEquals(guia.getId(), detalle.guias().get(0).id());
        assertEquals(usuario.getId(), detalle.guias().get(0).choferId());
    }

    @Test
    void obtenerChoferDeEmpresaFallaSiNoEsChoferDeLaEmpresa() {
        UUID choferId = UUID.randomUUID();
        when(
            servicio.usuarioRepositorio.choferDeEmpresa(EMPRESA_ID, choferId)
        ).thenReturn(Optional.empty());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerChoferDeEmpresa(EMPRESA_ID, choferId)
        );
        assertEquals(CodigoError.CHOFER_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void patronBusquedaIgnoraMayusculasTildesYComodines() {
        assertEquals("%", UsuarioServicio.patronBusqueda(null));
        assertEquals("%perez%", UsuarioServicio.patronBusqueda(" PÉrez "));
        assertEquals("%a\\%b\\_c%", UsuarioServicio.patronBusqueda("a%b_c"));
    }

    @Test
    void agregarEncargadoRegistraALaPersonaConLosDatosDeLaPdiYLaAsociaALaEmpresa() {
        when(servicio.pdi.obtener("12345678")).thenReturn(
            Optional.of(new DatosPersona("Ana", "Perez", NACIMIENTO))
        );

        DetalleUsuarioDto detalle = servicio.agregarEncargado(
            "1.234.567-8",
            EMPRESA_ID
        );

        Usuario creado = insertado();
        assertEquals(creado.getId(), detalle.id());
        assertEquals("12345678", creado.getCi());
        assertEquals("Ana", creado.getNombre());
        assertEquals("Perez", creado.getApellido());
        assertEquals(NACIMIENTO, creado.getFechaNacimiento());
        assertNull(creado.getEmail(), "el correo lo informa gub.uy despues");
        assertNull(creado.getContrasenia());
        EncargadoEmpresa encargado = encargadoInsertado();
        assertSame(creado, encargado.getUsuario());
        verify(servicio.encargadoEmpresaRepositorio).asociar(
            encargado.getId(),
            EMPRESA_ID
        );
        verify(servicio.usuarioRepositorio, never()).porEmail(any());
    }

    @Test
    void agregarEncargadoLeAsignaElRolAUnUsuarioExistenteSinConsultarLaPdi() {
        Usuario usuario = registrado("12345678");

        DetalleUsuarioDto detalle = servicio.agregarEncargado(
            "1.234.567-8",
            EMPRESA_ID
        );

        assertEquals(usuario.getId(), detalle.id());
        EncargadoEmpresa encargado = encargadoInsertado();
        assertSame(usuario, encargado.getUsuario());
        verify(servicio.encargadoEmpresaRepositorio).asociar(
            encargado.getId(),
            EMPRESA_ID
        );
        verifyNoInteractions(servicio.pdi);
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void agregarEncargadoReusaElRolDeQuienYaEsEncargadoDeOtraEmpresa() {
        Usuario usuario = registrado("12345678");
        EncargadoEmpresa existente = conId(new EncargadoEmpresa());
        when(
            servicio.encargadoEmpresaRepositorio.porUsuario(usuario)
        ).thenReturn(Optional.of(existente));

        servicio.agregarEncargado("12345678", EMPRESA_ID);

        verify(servicio.encargadoEmpresaRepositorio, never()).insert(any());
        verify(servicio.encargadoEmpresaRepositorio).asociar(
            existente.getId(),
            EMPRESA_ID
        );
    }

    @Test
    void agregarEncargadoRechazaAQuienYaEsEncargadoDeLaEmpresa() {
        Usuario usuario = registrado("12345678");
        when(
            servicio.encargadoEmpresaRepositorio.porUsuario(usuario)
        ).thenReturn(Optional.of(conId(new EncargadoEmpresa())));
        when(
            servicio.encargadoEmpresaRepositorio.gestiona(
                usuario.getId(),
                EMPRESA_ID
            )
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.agregarEncargado("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.YA_TIENE_ROL, e.codigo());
        verify(servicio.encargadoEmpresaRepositorio, never()).asociar(
            any(),
            any()
        );
    }

    @Test
    void agregarEncargadoRechazaUnaCedulaQueLaPdiNoConoce() {
        when(servicio.pdi.obtener("12345678")).thenReturn(Optional.empty());

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.agregarEncargado("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.PERSONA_NO_ENCONTRADA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
        verify(servicio.encargadoEmpresaRepositorio, never()).insert(any());
    }

    @Test
    void agregarEncargadoRechazaAUnMenorDeEdad() {
        when(servicio.pdi.obtener("12345678")).thenReturn(
            Optional.of(
                new DatosPersona("Ana", "Perez", HOY.minusYears(18).plusDays(1))
            )
        );

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.agregarEncargado("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.MENOR_DE_EDAD, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void conExactamenteDieciochoAniosPuedeSerEncargado() {
        when(servicio.pdi.obtener("12345678")).thenReturn(
            Optional.of(new DatosPersona("Ana", "Perez", HOY.minusYears(18)))
        );

        servicio.agregarEncargado("12345678", EMPRESA_ID);

        encargadoInsertado();
    }

    @Test
    void agregarEncargadoRechazaUnaCedulaConFormatoInvalido() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.agregarEncargado("12-34", EMPRESA_ID)
        );

        assertEquals(CodigoError.CI_INVALIDA, e.codigo());
        verifyNoInteractions(servicio.pdi);
    }

    @Test
    void agregarEncargadoRechazaUnaEmpresaInexistente() {
        UUID otra = UUID.randomUUID();
        when(servicio.empresaRepositorio.findById(otra)).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.agregarEncargado("12345678", otra)
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(servicio.pdi);
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void agregarEncargadoRechazaUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.agregarEncargado("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.EMPRESA_DADA_DE_BAJA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void unEncargadoSoloAgregaGenteEnSusEmpresas() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.agregarChofer("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void unEncargadoAgregaChoferesEnSusEmpresas() {
        comoEncargado(true);
        personaEnLaPdi("12345678");

        servicio.agregarChofer("12345678", EMPRESA_ID);

        verify(servicio.choferRepositorio).asociar(any(), eq(EMPRESA_ID));
    }

    @Test
    void agregarChoferRegistraALaPersonaYLaAsociaALaEmpresa() {
        personaEnLaPdi("12345678");

        DetalleUsuarioDto detalle = servicio.agregarChofer(
            "12345678",
            EMPRESA_ID
        );

        Usuario creado = insertado();
        assertEquals(creado.getId(), detalle.id());
        ArgumentCaptor<Chofer> captor = ArgumentCaptor.forClass(Chofer.class);
        verify(servicio.choferRepositorio).insert(captor.capture());
        assertSame(creado, captor.getValue().getUsuario());
        verify(servicio.choferRepositorio).asociar(
            captor.getValue().getId(),
            EMPRESA_ID
        );
    }

    @Test
    void agregarChoferLeAsignaElRolAUnUsuarioExistenteSinConsultarLaPdi() {
        Usuario usuario = registrado("12345678");

        DetalleUsuarioDto detalle = servicio.agregarChofer(
            "12345678",
            EMPRESA_ID
        );

        assertEquals(usuario.getId(), detalle.id());
        ArgumentCaptor<Chofer> captor = ArgumentCaptor.forClass(Chofer.class);
        verify(servicio.choferRepositorio).insert(captor.capture());
        assertSame(usuario, captor.getValue().getUsuario());
        verify(servicio.choferRepositorio).asociar(
            captor.getValue().getId(),
            EMPRESA_ID
        );
        verifyNoInteractions(servicio.pdi);
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void agregarChoferReusaElRolDeQuienYaEsChoferDeOtraEmpresa() {
        Usuario usuario = registrado("12345678");
        Chofer existente = conId(new Chofer());
        when(servicio.choferRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(existente)
        );

        servicio.agregarChofer("12345678", EMPRESA_ID);

        verify(servicio.choferRepositorio, never()).insert(any());
        verify(servicio.choferRepositorio).asociar(
            existente.getId(),
            EMPRESA_ID
        );
    }

    @Test
    void agregarChoferRechazaAQuienYaEsChoferDeLaEmpresa() {
        Usuario usuario = registrado("12345678");
        Chofer existente = conId(new Chofer());
        when(servicio.choferRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(existente)
        );
        when(
            servicio.choferRepositorio.deEmpresa(usuario.getId(), EMPRESA_ID)
        ).thenReturn(Optional.of(existente));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.agregarChofer("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.YA_TIENE_ROL, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void agregarChoferDeUnUsuarioExistenteRechazaUnaEmpresaQueElEncargadoNoGestiona() {
        registrado("12345678");
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.agregarChofer("12345678", EMPRESA_ID)
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void agregarFuncionarioRegistraALaPersonaConElRol() {
        personaEnLaPdi("12345678");

        DetalleUsuarioDto detalle = servicio.agregarFuncionario("12345678");

        Usuario creado = insertado();
        assertEquals(creado.getId(), detalle.id());
        assertFalse(detalle.tieneContrasenia());
        assertEquals("Ana", creado.getNombre());
        ArgumentCaptor<Funcionario> captor = ArgumentCaptor.forClass(
            Funcionario.class
        );
        verify(servicio.funcionarioRepositorio).insert(captor.capture());
        assertSame(creado, captor.getValue().getUsuario());
    }

    @Test
    void agregarFuncionarioRechazaUnaCedulaYaRegistrada() {
        registrado("12345678");

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.agregarFuncionario("12345678")
        );

        assertEquals(CodigoError.CI_EN_USO, e.codigo());
        verifyNoInteractions(servicio.pdi);
        verify(servicio.funcionarioRepositorio, never()).insert(any());
    }

    @Test
    void agregarFuncionarioRechazaAUnMenorDeEdad() {
        when(servicio.pdi.obtener("12345678")).thenReturn(
            Optional.of(
                new DatosPersona("Ana", "Perez", HOY.minusYears(18).plusDays(1))
            )
        );

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.agregarFuncionario("12345678")
        );

        assertEquals(CodigoError.MENOR_DE_EDAD, e.codigo());
        verify(servicio.funcionarioRepositorio, never()).insert(any());
    }

    @Test
    void completarEmailGuardaElCorreoSiNoTenia() {
        Usuario usuario = registrado("12345678");
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );

        servicio.completarEmail(usuario.getId(), " ana@example.uy ");

        assertEquals("ana@example.uy", usuario.getEmail());
        verify(servicio.usuarioRepositorio).update(usuario);
    }

    @Test
    void completarEmailNoPisaUnCorreoExistente() {
        Usuario usuario = registrado("12345678");
        usuario.setEmail("ana@example.uy");
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );

        servicio.completarEmail(usuario.getId(), "otro@example.uy");

        assertEquals("ana@example.uy", usuario.getEmail());
        verify(servicio.usuarioRepositorio, never()).update(any(Usuario.class));
    }

    @Test
    void completarEmailRechazaElCorreoDeOtroUsuario() {
        Usuario usuario = registrado("12345678");
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );
        when(servicio.usuarioRepositorio.porEmail("ana@example.uy")).thenReturn(
            Optional.of(conId(new Usuario()))
        );

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.completarEmail(usuario.getId(), "ana@example.uy")
        );

        assertEquals(CodigoError.EMAIL_EN_USO, e.codigo());
        assertNull(usuario.getEmail());
        verify(servicio.usuarioRepositorio, never()).update(any(Usuario.class));
    }

    @Test
    void registraAlCiudadanoSinContraseniaYConLosDatosNormalizados() {
        UUID id = servicio.registrarCiudadano(CIUDADANO);

        Usuario creado = insertado();
        assertEquals(id, creado.getId());
        assertEquals("12345678", creado.getCi());
        assertEquals("ana@example.uy", creado.getEmail());
        assertEquals("Ana", creado.getNombre());
        assertEquals("Perez", creado.getApellido());
        assertEquals(NACIMIENTO, creado.getFechaNacimiento());
        assertNull(creado.getContrasenia());
        verify(servicio.administradorRepositorio, never()).insert(any());
        verify(servicio.autoridadRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnaCedulaSinDigitos() {
        NuevoUsuario sinDigitos = new NuevoUsuario(
            "sin cedula",
            "Ana",
            "Perez",
            "ana@example.uy",
            NACIMIENTO
        );
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.registrarCiudadano(sinDigitos)
        );
        assertEquals(CodigoError.CI_INVALIDA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void elUsuarioInternoTieneContraseniaYSuRol() {
        DetalleUsuarioDto detalle = servicio.crearUsuarioInterno(INTERNO);

        assertEquals(List.of("ADMINISTRADOR"), detalle.roles());
        assertTrue(detalle.tieneContrasenia());

        assertEquals("hash", insertado().getContrasenia());
        verify(servicio.administradorRepositorio).insert(
            any(Administrador.class)
        );
    }

    @Test
    void elUsuarioInternoNoPuedeTenerRolesDeCiudadano() {
        CrearUsuarioDto chofer = new CrearUsuarioDto(
            "87654321",
            "Juan",
            "Gomez",
            "juan@example.uy",
            NACIMIENTO,
            null,
            List.of("chofer")
        );

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.crearUsuarioInterno(chofer)
        );

        assertEquals(CodigoError.ROL_INVALIDO, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void noRegistraUnaCedulaRepetida() {
        when(servicio.usuarioRepositorio.porCi("12345678")).thenReturn(
            Optional.of(conId(new Usuario()))
        );

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.registrarCiudadano(CIUDADANO)
        );
        assertEquals(CodigoError.CI_EN_USO, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void noRegistraUnCorreoRepetido() {
        when(
            servicio.usuarioRepositorio.porEmail("juan@example.uy")
        ).thenReturn(Optional.of(conId(new Usuario())));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearUsuarioInterno(INTERNO)
        );
        assertEquals(CodigoError.EMAIL_EN_USO, e.codigo());
        verify(servicio.administradorRepositorio, never()).insert(any());
    }

    @Test
    void alModificarPuedeConservarSuPropiaCedulaYCorreo() {
        Usuario existente = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));
        when(servicio.usuarioRepositorio.porCi("87654321")).thenReturn(
            Optional.of(existente)
        );
        when(
            servicio.usuarioRepositorio.porEmail("juan@example.uy")
        ).thenReturn(Optional.of(existente));
        when(servicio.usuarioRepositorio.update(existente)).thenReturn(
            existente
        );

        servicio.modificarUsuario(existente.getId(), modificacion());

        verify(servicio.usuarioRepositorio).update(existente);
    }

    @Test
    void alModificarNoPuedeTomarElCorreoDeOtro() {
        Usuario existente = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));
        when(
            servicio.usuarioRepositorio.porEmail("juan@example.uy")
        ).thenReturn(Optional.of(conId(new Usuario())));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.modificarUsuario(existente.getId(), modificacion())
        );
        assertEquals(CodigoError.EMAIL_EN_USO, e.codigo());
        verify(servicio.usuarioRepositorio, never()).update(any(Usuario.class));
    }

    @Test
    void daDeBajaAlUsuarioConLaFechaActual() {
        Usuario existente = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));
        when(servicio.usuarioRepositorio.update(existente)).thenReturn(
            existente
        );

        servicio.darDeBaja(existente.getId());

        assertNotNull(existente.getFechaBaja());
        verify(servicio.usuarioRepositorio).update(existente);
    }

    @Test
    void darDeBajaAUnUsuarioYaDadoDeBajaConservaLaFechaOriginal() {
        Usuario existente = conId(new Usuario());
        Instant original = Instant.parse("2026-01-01T00:00:00Z");
        existente.setFechaBaja(original);
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));

        servicio.darDeBaja(existente.getId());

        assertEquals(original, existente.getFechaBaja());
        verify(servicio.usuarioRepositorio, never()).update(any(Usuario.class));
    }

    @Test
    void unAdministradorNoPuedeDarseDeBajaASiMismo() {
        Usuario existente = conId(new Usuario());
        Principal yo = mock(Principal.class);
        when(yo.getName()).thenReturn(existente.getId().toString());
        when(servicio.contexto.getCallerPrincipal()).thenReturn(yo);

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.darDeBaja(existente.getId())
        );
        assertEquals(CodigoError.AUTO_BAJA_NO_PERMITIDA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).update(any(Usuario.class));
    }

    @Test
    void elDetalleListaTodosLosRolesDelUsuario() {
        Usuario existente = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));
        when(servicio.roles.de(existente)).thenReturn(
            EnumSet.of(Rol.FUNCIONARIO, Rol.CHOFER)
        );

        assertEquals(
            List.of("CHOFER", "FUNCIONARIO"),
            servicio.obtener(existente.getId()).roles()
        );
    }

    @Test
    void elPerfilEsElDelUsuarioDeLaSesionConTodosSusRoles() {
        Usuario yo = conId(new Usuario());
        yo.setCi("12345678");
        Principal principal = mock(Principal.class);
        when(principal.getName()).thenReturn(yo.getId().toString());
        when(servicio.contexto.getCallerPrincipal()).thenReturn(principal);
        when(servicio.usuarioRepositorio.findById(yo.getId())).thenReturn(
            Optional.of(yo)
        );
        when(servicio.roles.de(yo)).thenReturn(
            EnumSet.of(Rol.ENCARGADO_EMPRESA, Rol.CHOFER)
        );

        DetalleUsuarioDto perfil = servicio.obtenerPerfil();

        assertEquals(yo.getId(), perfil.id());
        assertEquals("12345678", perfil.ci());
        assertEquals(List.of("CHOFER", "ENCARGADO_EMPRESA"), perfil.roles());
    }

    @Test
    void elPerfilDeUnUsuarioQueYaNoExisteEsNoEncontrado() {
        when(servicio.usuarioRepositorio.findById(any(UUID.class))).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerPerfil()
        );
        assertEquals(CodigoError.USUARIO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void daDeAltaAlUsuarioDadoDeBaja() {
        Usuario existente = conId(new Usuario());
        existente.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));
        when(
            servicio.usuarioRepositorio.findById(existente.getId())
        ).thenReturn(Optional.of(existente));
        when(servicio.usuarioRepositorio.update(existente)).thenReturn(
            existente
        );

        servicio.darDeAlta(existente.getId());

        assertNull(existente.getFechaBaja());
        verify(servicio.usuarioRepositorio).update(existente);
    }

    private static ModificarUsuarioDto modificacion() {
        return new ModificarUsuarioDto(
            "87654321",
            "Juan",
            "Gomez",
            "juan@example.uy",
            NACIMIENTO
        );
    }

    @Test
    void asignarRolRechazaUnUsuarioInexistente() {
        UUID id = UUID.randomUUID();
        when(servicio.usuarioRepositorio.findById(id)).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.asignarRol(id, rol("FUNCIONARIO"))
        );

        assertEquals(CodigoError.USUARIO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void asignarRolRechazaUnRolInvalido() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.asignarRol(usuario.getId(), rol("GERENTE"))
        );

        assertEquals(CodigoError.ROL_INVALIDO, e.codigo());
    }

    @Test
    void asignarFuncionarioCreaElRol() {
        Usuario usuario = existente();

        servicio.asignarRol(usuario.getId(), rol("funcionario"));

        ArgumentCaptor<Funcionario> captor = ArgumentCaptor.forClass(
            Funcionario.class
        );
        verify(servicio.funcionarioRepositorio).insert(captor.capture());
        assertSame(usuario, captor.getValue().getUsuario());
    }

    @Test
    void asignarRolRechazaUnRolQueYaTiene() {
        Usuario usuario = existente();
        when(servicio.roles.tiene(usuario, Rol.FUNCIONARIO)).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.asignarRol(usuario.getId(), rol("FUNCIONARIO"))
        );

        assertEquals(CodigoError.YA_TIENE_ROL, e.codigo());
        verify(servicio.funcionarioRepositorio, never()).insert(any());
    }

    @Test
    void asignarChoferRequiereEmpresa() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.asignarRol(usuario.getId(), rol("CHOFER"))
        );

        assertEquals(CodigoError.EMPRESA_REQUERIDA, e.codigo());
        verify(servicio.choferRepositorio, never()).insert(any());
    }

    @Test
    void asignarFuncionarioNoLlevaEmpresa() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.asignarRol(
                    usuario.getId(),
                    new AsignarRolDto("FUNCIONARIO", EMPRESA_ID, null)
                )
        );

        assertEquals(CodigoError.EMPRESA_NO_PERMITIDA, e.codigo());
        verify(servicio.funcionarioRepositorio, never()).insert(any());
    }

    @Test
    void asignarChoferRechazaUnaEmpresaInexistente() {
        Usuario usuario = existente();
        UUID otra = UUID.randomUUID();
        when(servicio.empresaRepositorio.findById(otra)).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.asignarRol(
                    usuario.getId(),
                    new AsignarRolDto("CHOFER", otra, null)
                )
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void asignarChoferRechazaUnaEmpresaDadaDeBaja() {
        Usuario usuario = existente();
        empresa.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.asignarRol(usuario.getId(), chofer())
        );

        assertEquals(CodigoError.EMPRESA_DADA_DE_BAJA, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void asignarChoferCreaElRolYLoAsociaALaEmpresa() {
        Usuario usuario = existente();

        servicio.asignarRol(usuario.getId(), chofer());

        ArgumentCaptor<Chofer> captor = ArgumentCaptor.forClass(Chofer.class);
        verify(servicio.choferRepositorio).insert(captor.capture());
        assertSame(usuario, captor.getValue().getUsuario());
        verify(servicio.choferRepositorio).asociar(
            captor.getValue().getId(),
            EMPRESA_ID
        );
    }

    @Test
    void asignarChoferDeOtraEmpresaReusaElRol() {
        Usuario usuario = existente();
        Chofer existente = conId(new Chofer());
        when(servicio.choferRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(existente)
        );

        servicio.asignarRol(usuario.getId(), chofer());

        verify(servicio.choferRepositorio, never()).insert(any());
        verify(servicio.choferRepositorio).asociar(
            existente.getId(),
            EMPRESA_ID
        );
    }

    @Test
    void asignarChoferRechazaAQuienYaEsChoferDeLaEmpresa() {
        Usuario usuario = existente();
        Chofer existente = conId(new Chofer());
        when(servicio.choferRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(existente)
        );
        when(
            servicio.choferRepositorio.deEmpresa(usuario.getId(), EMPRESA_ID)
        ).thenReturn(Optional.of(existente));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.asignarRol(usuario.getId(), chofer())
        );

        assertEquals(CodigoError.YA_TIENE_ROL, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void asignarEncargadoDeOtraEmpresaReusaElRol() {
        Usuario usuario = existente();
        EncargadoEmpresa existente = conId(new EncargadoEmpresa());
        when(
            servicio.encargadoEmpresaRepositorio.porUsuario(usuario)
        ).thenReturn(Optional.of(existente));

        servicio.asignarRol(
            usuario.getId(),
            new AsignarRolDto("ENCARGADO_EMPRESA", EMPRESA_ID, null)
        );

        verify(servicio.encargadoEmpresaRepositorio, never()).insert(any());
        verify(servicio.encargadoEmpresaRepositorio).asociar(
            existente.getId(),
            EMPRESA_ID
        );
    }

    @Test
    void asignarEncargadoRechazaAQuienYaEsEncargadoDeLaEmpresa() {
        Usuario usuario = existente();
        when(
            servicio.encargadoEmpresaRepositorio.porUsuario(usuario)
        ).thenReturn(Optional.of(conId(new EncargadoEmpresa())));
        when(
            servicio.encargadoEmpresaRepositorio.gestiona(
                usuario.getId(),
                EMPRESA_ID
            )
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.asignarRol(
                usuario.getId(),
                new AsignarRolDto("ENCARGADO_EMPRESA", EMPRESA_ID, null)
            )
        );

        assertEquals(CodigoError.YA_TIENE_ROL, e.codigo());
        verify(servicio.encargadoEmpresaRepositorio, never()).asociar(
            any(),
            any()
        );
    }

    @Test
    void asignarAdministradorAQuienNoTieneContraseniaLaRequiere() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.asignarRol(usuario.getId(), rol("ADMINISTRADOR"))
        );

        assertEquals(CodigoError.CONTRASENIA_REQUERIDA, e.codigo());
        verify(servicio.administradorRepositorio, never()).insert(any());
    }

    @Test
    void asignarAdministradorGuardaLaContraseniaSiNoTenia() {
        Usuario usuario = existente();
        when(servicio.usuarioRepositorio.update(usuario)).thenReturn(usuario);

        DetalleUsuarioDto detalle = servicio.asignarRol(
            usuario.getId(),
            new AsignarRolDto("ADMINISTRADOR", null, "contrasenia-segura")
        );

        assertEquals("hash", usuario.getContrasenia());
        assertTrue(detalle.tieneContrasenia());
        verify(servicio.usuarioRepositorio).update(usuario);
        verify(servicio.administradorRepositorio).insert(
            any(Administrador.class)
        );
    }

    @Test
    void asignarAutoridadAQuienYaTieneContraseniaNoLaCambia() {
        Usuario usuario = existente();
        usuario.setContrasenia("hash-anterior");

        servicio.asignarRol(usuario.getId(), rol("AUTORIDAD"));

        assertEquals("hash-anterior", usuario.getContrasenia());
        verify(servicio.usuarioRepositorio, never()).update(any());
        verify(servicio.autoridadRepositorio).insert(any(Autoridad.class));
    }

    @Test
    void asignarAutoridadRechazaContraseniaSiYaTiene() {
        Usuario usuario = existente();
        usuario.setContrasenia("hash-anterior");

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.asignarRol(
                    usuario.getId(),
                    new AsignarRolDto("AUTORIDAD", null, "contrasenia-nueva")
                )
        );

        assertEquals(CodigoError.CONTRASENIA_NO_PERMITIDA, e.codigo());
        assertEquals("hash-anterior", usuario.getContrasenia());
    }

    @Test
    void asignarChoferRechazaContrasenia() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.asignarRol(
                    usuario.getId(),
                    new AsignarRolDto(
                        "CHOFER",
                        EMPRESA_ID,
                        "contrasenia-segura"
                    )
                )
        );

        assertEquals(CodigoError.CONTRASENIA_NO_PERMITIDA, e.codigo());
        verify(servicio.choferRepositorio, never()).asociar(any(), any());
    }

    @Test
    void elUsuarioInternoAutoridadRequiereContrasenia() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.crearUsuarioInterno(interno("   ", "autoridad"))
        );

        assertEquals(CodigoError.CONTRASENIA_REQUERIDA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void elUsuarioInternoAutoridadGuardaLaContraseniaHasheada() {
        DetalleUsuarioDto detalle = servicio.crearUsuarioInterno(
            interno("contrasenia-segura", "autoridad")
        );

        assertEquals(List.of("AUTORIDAD"), detalle.roles());
        assertEquals("hash", insertado().getContrasenia());
        verify(servicio.autoridadRepositorio).insert(any(Autoridad.class));
    }

    @Test
    void elUsuarioInternoConAmbosRolesLosRecibeTodos() {
        DetalleUsuarioDto detalle = servicio.crearUsuarioInterno(
            interno("contrasenia-segura", "administrador", "autoridad")
        );

        assertEquals(2, detalle.roles().size());
        verify(servicio.administradorRepositorio).insert(
            any(Administrador.class)
        );
        verify(servicio.autoridadRepositorio).insert(any(Autoridad.class));
    }

    @Test
    void elUsuarioInternoSinRolesNoLlevaContrasenia() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.crearUsuarioInterno(interno("contrasenia-segura"))
        );

        assertEquals(CodigoError.CONTRASENIA_NO_PERMITIDA, e.codigo());
        verify(servicio.usuarioRepositorio, never()).insert(any(Usuario.class));
    }

    @Test
    void darDeAltaAUnUsuarioActivoNoLoModifica() {
        Usuario usuario = existente();

        servicio.darDeAlta(usuario.getId());

        assertNull(usuario.getFechaBaja());
        verify(servicio.usuarioRepositorio, never()).update(any());
    }

    @Test
    void obtenerDevuelveElDetalleDelUsuario() {
        Usuario usuario = existente();
        when(servicio.roles.de(usuario)).thenReturn(EnumSet.of(Rol.CHOFER));

        DetalleUsuarioDto detalle = servicio.obtener(usuario.getId());

        assertEquals(usuario.getId(), detalle.id());
        assertEquals(List.of("CHOFER"), detalle.roles());
    }

    @Test
    void listarFiltraPorEstadoYRolYTraeLosRolesDeLaPagina() {
        Usuario ana = conId(new Usuario());
        Usuario juan = conId(new Usuario());
        PageRequest pedido = PageRequest.ofPage(2);
        when(
            servicio.usuarioRepositorio.filtrar(
                eq("%ana%"),
                eq("ACTIVO"),
                eq("CHOFER"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(ana, juan), 12));
        when(servicio.roles.de(List.of(ana.getId(), juan.getId()))).thenReturn(
            Map.of(
                ana.getId(),
                EnumSet.of(Rol.CHOFER, Rol.FUNCIONARIO),
                juan.getId(),
                EnumSet.noneOf(Rol.class)
            )
        );

        Page<ResumenUsuarioDto> pagina = servicio.listar(
            "Ana",
            EstadoUsuario.ACTIVO,
            Rol.CHOFER,
            pedido,
            List.of()
        );

        assertEquals(12, pagina.totalElements());
        assertEquals(pedido, pagina.pageRequest());
        assertEquals(ana.getId(), pagina.content().get(0).id());
        assertEquals(
            Set.of("CHOFER", "FUNCIONARIO"),
            Set.copyOf(pagina.content().get(0).roles())
        );
        assertEquals(juan.getId(), pagina.content().get(1).id());
        assertTrue(pagina.content().get(1).roles().isEmpty());
    }

    @Test
    void listarSinFiltrosPideTodos() {
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.usuarioRepositorio.filtrar(
                eq("%"),
                eq("TODOS"),
                eq("TODOS"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(), 0));
        when(servicio.roles.de(List.<UUID>of())).thenReturn(Map.of());

        Page<ResumenUsuarioDto> pagina = servicio.listar(
            "  ",
            null,
            null,
            pedido,
            List.of()
        );

        assertTrue(pagina.content().isEmpty());
    }

    @Test
    void listarChoferesDeEmpresaDevuelveLosResumenes() {
        Usuario ana = conId(new Usuario());
        ana.setCi("12345678");
        ana.setNombre("Ana");
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.usuarioRepositorio.choferesDeEmpresa(
                eq(EMPRESA_ID),
                eq("%ana%"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(ana), 1));

        Page<ResumenChoferDto> pagina = servicio.listarChoferesDeEmpresa(
            EMPRESA_ID,
            "ana",
            pedido,
            List.of()
        );

        verify(servicio.accesoEmpresa).exigirAcceso(EMPRESA_ID);
        assertEquals(1, pagina.totalElements());
        assertEquals(ana.getId(), pagina.content().get(0).id());
        assertEquals("12345678", pagina.content().get(0).ci());
        assertEquals("Ana", pagina.content().get(0).nombre());
    }

    @Test
    void listarEncargadosDeEmpresaDevuelveLosResumenes() {
        Usuario ana = conId(new Usuario());
        ana.setApellido("Perez");
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.usuarioRepositorio.encargadosDeEmpresa(
                eq(EMPRESA_ID),
                eq("%"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(ana), 1));

        Page<ResumenEncargadoDto> pagina = servicio.listarEncargadosDeEmpresa(
            EMPRESA_ID,
            null,
            pedido,
            List.of()
        );

        verify(servicio.accesoEmpresa).exigirAcceso(EMPRESA_ID);
        assertEquals(ana.getId(), pagina.content().get(0).id());
        assertEquals("Perez", pagina.content().get(0).apellido());
    }

    @Test
    void listarEncargadosDeEmpresaExigeAcceso() {
        doThrow(
            new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada"
            )
        )
            .when(servicio.accesoEmpresa)
            .exigirAcceso(EMPRESA_ID);

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.listarEncargadosDeEmpresa(
                EMPRESA_ID,
                null,
                PageRequest.ofPage(1),
                List.of()
            )
        );
        verifyNoInteractions(servicio.usuarioRepositorio);
    }

    @Test
    void obtenerEncargadoDeEmpresaDevuelveElDetalle() {
        Usuario usuario = conId(new Usuario());
        usuario.setCi("12345678");
        usuario.setEmail("ana@example.uy");
        usuario.setFechaNacimiento(NACIMIENTO);
        when(
            servicio.usuarioRepositorio.encargadoDeEmpresa(
                EMPRESA_ID,
                usuario.getId()
            )
        ).thenReturn(Optional.of(usuario));

        DetalleEncargadoDto detalle = servicio.obtenerEncargadoDeEmpresa(
            EMPRESA_ID,
            usuario.getId()
        );

        verify(servicio.accesoEmpresa).exigirAcceso(EMPRESA_ID);
        assertEquals(usuario.getId(), detalle.id());
        assertEquals("12345678", detalle.ci());
        assertEquals("ana@example.uy", detalle.email());
        assertEquals(NACIMIENTO, detalle.fechaNacimiento());
    }

    @Test
    void obtenerEncargadoDeEmpresaFallaSiNoEsEncargadoDeLaEmpresa() {
        UUID encargadoId = UUID.randomUUID();
        when(
            servicio.usuarioRepositorio.encargadoDeEmpresa(
                EMPRESA_ID,
                encargadoId
            )
        ).thenReturn(Optional.empty());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerEncargadoDeEmpresa(EMPRESA_ID, encargadoId)
        );
        assertEquals(CodigoError.ENCARGADO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void obtenerChoferDeEmpresaSinGuiasNoConsultaAsignaciones() {
        Usuario usuario = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.choferDeEmpresa(
                EMPRESA_ID,
                usuario.getId()
            )
        ).thenReturn(Optional.of(usuario));
        when(
            servicio.guiaRepositorio.deChoferEnEmpresa(
                usuario.getId(),
                EMPRESA_ID,
                EstadoGuia.TODAS
            )
        ).thenReturn(List.of());

        DetalleChoferDto detalle = servicio.obtenerChoferDeEmpresa(
            EMPRESA_ID,
            usuario.getId()
        );

        assertTrue(detalle.guias().isEmpty());
        verify(servicio.guiaRepositorio, never()).asignaciones(any());
    }

    @Test
    void obtenerChoferDeEmpresaConAsignacionesRepetidasUsaLaPrimera() {
        Usuario usuario = conId(new Usuario());
        when(
            servicio.usuarioRepositorio.choferDeEmpresa(
                EMPRESA_ID,
                usuario.getId()
            )
        ).thenReturn(Optional.of(usuario));
        Guia guia = conId(new Guia());
        guia.setEmpresa(empresa);
        guia.setFecha(NACIMIENTO);
        guia.setEstado(EstadoGuia.PENDIENTE);
        when(
            servicio.guiaRepositorio.deChoferEnEmpresa(
                usuario.getId(),
                EMPRESA_ID,
                EstadoGuia.TODAS
            )
        ).thenReturn(List.of(guia));
        when(servicio.guiaRepositorio.asignaciones(any())).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "ABC1234", "Ana", "Perez"),
                new AsignacionGuia(guia.getId(), "XYZ9876", "Juan", "Gomez")
            )
        );

        DetalleChoferDto detalle = servicio.obtenerChoferDeEmpresa(
            EMPRESA_ID,
            usuario.getId()
        );

        assertEquals(1, detalle.guias().size());
        assertEquals("ABC1234", detalle.guias().get(0).vehiculoMatricula());
    }

    @Test
    void patronBusquedaEnBlancoNoFiltraYEscapaLaBarra() {
        assertEquals("%", UsuarioServicio.patronBusqueda("   "));
        assertEquals("%a\\\\b%", UsuarioServicio.patronBusqueda("a\\b"));
    }

    @Test
    void asignarEncargadoAQuienNoLoEraCreaElRolYLoAsocia() {
        Usuario usuario = existente();
        when(
            servicio.encargadoEmpresaRepositorio.porUsuario(usuario)
        ).thenReturn(Optional.empty());

        servicio.asignarRol(
            usuario.getId(),
            new AsignarRolDto("ENCARGADO_EMPRESA", EMPRESA_ID, null)
        );

        EncargadoEmpresa creado = encargadoInsertado();
        assertSame(usuario, creado.getUsuario());
        verify(servicio.encargadoEmpresaRepositorio).asociar(
            creado.getId(),
            EMPRESA_ID
        );
    }

    @Test
    void asignarAdministradorConContraseniaEnBlancoLaRequiere() {
        Usuario usuario = existente();

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.asignarRol(
                    usuario.getId(),
                    new AsignarRolDto("ADMINISTRADOR", null, "  ")
                )
        );

        assertEquals(CodigoError.CONTRASENIA_REQUERIDA, e.codigo());
    }

    private static CrearUsuarioDto interno(
        String contrasenia,
        String... roles
    ) {
        return new CrearUsuarioDto(
            "87654321",
            "Juan",
            "Gomez",
            "juan@example.uy",
            NACIMIENTO,
            contrasenia,
            List.of(roles)
        );
    }

    /** Usuario que se encuentra por id, sin contrasenia ni roles. */
    private Usuario existente() {
        Usuario usuario = conId(new Usuario());
        usuario.setCi("12345678");
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );
        return usuario;
    }

    private static AsignarRolDto rol(String rol) {
        return new AsignarRolDto(rol, null, null);
    }

    private AsignarRolDto chofer() {
        return new AsignarRolDto("CHOFER", EMPRESA_ID, null);
    }

    /** Usuario ya registrado con esa cedula, sin correo. */
    private Usuario registrado(String ci) {
        Usuario usuario = conId(new Usuario());
        usuario.setCi(ci);
        when(servicio.usuarioRepositorio.porCi(ci)).thenReturn(
            Optional.of(usuario)
        );
        return usuario;
    }

    private void personaEnLaPdi(String ci) {
        when(servicio.pdi.obtener(ci)).thenReturn(
            Optional.of(new DatosPersona("Ana", "Perez", NACIMIENTO))
        );
    }

    /** El caller es un encargado que gestiona (o no) la empresa. */
    private void comoEncargado(boolean gestiona) {
        when(
            servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)
        ).thenReturn(true);
        when(servicio.accesoEmpresa.esEncargadoDe(EMPRESA_ID)).thenReturn(
            gestiona
        );
    }

    private EncargadoEmpresa encargadoInsertado() {
        ArgumentCaptor<EncargadoEmpresa> captor = ArgumentCaptor.forClass(
            EncargadoEmpresa.class
        );
        verify(servicio.encargadoEmpresaRepositorio).insert(captor.capture());
        return captor.getValue();
    }

    private Usuario insertado() {
        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(servicio.usuarioRepositorio).insert(captor.capture());
        return captor.getValue();
    }
}
