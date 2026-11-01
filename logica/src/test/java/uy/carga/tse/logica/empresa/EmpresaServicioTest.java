package uy.carga.tse.logica.empresa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import java.io.ByteArrayInputStream;
import java.security.Principal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.permiso.DatosPermisoDto;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.Permiso;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;

class EmpresaServicioTest {

    private static final UUID USUARIO_ID = UUID.randomUUID();
    private static final DatosPermisoDto DATOS = new DatosPermisoDto(
        "ABC123",
        "2027-12-31"
    );
    private static final ArchivoSubido SUBIDO = new ArchivoSubido(
        "permiso.pdf",
        new ByteArrayInputStream(new byte[0])
    );

    private static final String CI = "1.234.567-8";
    private static final Instant BAJA = Instant.parse("2026-10-01T12:00:00Z");

    private static final String URL_ARCHIVO =
        "http://localhost:8080/api/archivos/firmado";

    private final EmpresaServicio servicio = new EmpresaServicio();
    private final Empresa empresa = conId(new Empresa());

    @BeforeEach
    void preparar() {
        empresa.setRubro(Rubro.OTRO);
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.permisoRepositorio = mock(PermisoRepositorio.class);
        servicio.encargadoRepositorio = mock(EncargadoEmpresaRepositorio.class);
        servicio.choferRepositorio = mock(ChoferRepositorio.class);
        servicio.usuarioServicio = mock(UsuarioServicioLocal.class);
        servicio.servicioArchivos = mock(ArchivoServicioLocal.class);
        servicio.contexto = mock(SessionContext.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.empresaMapper = new EmpresaMapperImpl();

        Principal caller = () -> USUARIO_ID.toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(servicio.empresaRepositorio.findById(empresa.getId())).thenReturn(
            Optional.of(empresa)
        );
        when(
            servicio.servicioArchivos.adjuntos(
                anyString(),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());
        when(servicio.permisoRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.permisoRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
    }

    @Test
    void creaUnPermisoAunqueYaTengaOtros() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        permisosDeLaEmpresa(permiso("OTRO-1"), permiso("OTRO-2"));

        DetallePermisoDto detalle = servicio.crearPermiso(
            empresa.getId(),
            DATOS,
            SUBIDO
        );

        assertEquals("ABC123", detalle.codigoValidacion());
        assertEquals(LocalDate.of(2027, 12, 31), detalle.fechaVencimiento());
        assertEquals("permiso.pdf", detalle.nombreArchivo());
        assertEquals(URL_ARCHIVO, detalle.urlArchivo());
        verify(servicio.permisoRepositorio).insert(any());
        verify(servicio.permisoRepositorio, never()).update(any());
    }

    @Test
    void noCreaUnPermisoConElCodigoDeOtroDeLaEmpresa() {
        comoEncargado(true);
        permisosDeLaEmpresa(permiso(" abc123 "));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearPermiso(empresa.getId(), DATOS, SUBIDO)
        );

        assertEquals(CodigoError.CODIGO_PERMISO_EN_USO, e.codigo());
        verify(servicio.permisoRepositorio, never()).insert(any());
        verifyNoInteractions(servicio.servicioArchivos);
    }

    @Test
    void reemplazaElPermisoIndicado() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        Permiso existente = permiso("VIEJO");
        permisoDeLaEmpresa(existente);

        DetallePermisoDto detalle = servicio.reemplazarPermiso(
            empresa.getId(),
            existente.getId(),
            DATOS,
            SUBIDO
        );

        assertEquals(existente.getId(), detalle.id());
        assertEquals("ABC123", existente.getCodigoValidacion());
        verify(servicio.permisoRepositorio).update(existente);
        verify(servicio.permisoRepositorio, never()).insert(any());
        verify(servicio.servicioArchivos).reemplazar(
            existente,
            Permiso.ADJUNTO_ARCHIVO,
            SUBIDO
        );
    }

    @Test
    void reemplazarConservandoElCodigoNoEsConflicto() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        Permiso existente = permiso("ABC123");
        permisoDeLaEmpresa(existente);
        permisosDeLaEmpresa(existente, permiso("OTRO"));

        servicio.reemplazarPermiso(
            empresa.getId(),
            existente.getId(),
            DATOS,
            SUBIDO
        );

        verify(servicio.permisoRepositorio).update(existente);
    }

    @Test
    void noReemplazaConElCodigoDeOtroPermisoDeLaEmpresa() {
        comoEncargado(true);
        Permiso existente = permiso("VIEJO");
        permisoDeLaEmpresa(existente);
        permisosDeLaEmpresa(existente, permiso("ABC123"));

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.reemplazarPermiso(
                empresa.getId(),
                existente.getId(),
                DATOS,
                SUBIDO
            )
        );

        assertEquals(CodigoError.CODIGO_PERMISO_EN_USO, e.codigo());
        assertEquals("VIEJO", existente.getCodigoValidacion());
        verify(servicio.permisoRepositorio, never()).update(any());
    }

    @Test
    void noReemplazaUnPermisoDeOtraEmpresa() {
        comoEncargado(true);
        UUID ajeno = UUID.randomUUID();

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.reemplazarPermiso(
                    empresa.getId(),
                    ajeno,
                    DATOS,
                    SUBIDO
                )
        );

        assertEquals(CodigoError.PERMISO_NO_ENCONTRADO, e.codigo());
        verify(servicio.permisoRepositorio).deEmpresa(ajeno, empresa.getId());
        verifyNoInteractions(servicio.servicioArchivos);
    }

    @Test
    void eliminaElPermisoConSusArchivos() {
        comoEncargado(true);
        Permiso existente = permiso("ABC123");
        permisoDeLaEmpresa(existente);

        servicio.eliminarPermiso(empresa.getId(), existente.getId());

        verify(servicio.servicioArchivos).eliminarTodos(existente);
        verify(servicio.permisoRepositorio).delete(existente);
    }

    @Test
    void noEliminaUnPermisoDeOtraEmpresa() {
        comoEncargado(true);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.eliminarPermiso(empresa.getId(), UUID.randomUUID())
        );

        assertEquals(CodigoError.PERMISO_NO_ENCONTRADO, e.codigo());
        verify(servicio.permisoRepositorio, never()).delete(any());
        verifyNoInteractions(servicio.servicioArchivos);
    }

    @Test
    void rechazaArchivosQueNoSonPdf() {
        comoEncargado(true);
        archivoSubidoDeTipo("image/png");

        assertThrows(ValidacionNegocioException.class, () ->
            servicio.crearPermiso(empresa.getId(), DATOS, SUBIDO)
        );
    }

    @Test
    void respondeNoEncontradaAlEncargadoDeOtraEmpresa() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.crearPermiso(empresa.getId(), DATOS, SUBIDO)
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.permisoRepositorio, never()).insert(any());
    }

    @Test
    void listarMiasDevuelveLasEmpresasDelEncargado() {
        empresa.setNombre("Transportes SA");
        when(servicio.encargadoRepositorio.empresasDe(USUARIO_ID)).thenReturn(
            List.of(empresa)
        );

        List<ResumenEmpresaDto> empresas = servicio.listarMias();

        assertEquals(1, empresas.size());
        assertEquals(empresa.getId(), empresas.get(0).id());
        assertEquals("Transportes SA", empresas.get(0).nombre());
        verifyNoInteractions(servicio.choferRepositorio);
    }

    @Test
    void listarMiasDevuelveLasEmpresasParaLasQueTrabajaElChofer() {
        when(servicio.contexto.isCallerInRole(Roles.CHOFER)).thenReturn(true);
        when(servicio.choferRepositorio.empresasDe(USUARIO_ID)).thenReturn(
            List.of(empresa)
        );

        List<ResumenEmpresaDto> empresas = servicio.listarMias();

        assertEquals(1, empresas.size());
        assertEquals(empresa.getId(), empresas.get(0).id());
        verifyNoInteractions(servicio.encargadoRepositorio);
    }

    @Test
    void listarFiltraPorRubrosYTexto() {
        empresa.setNombre("Transportes SA");
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.empresaRepositorio.todas(
                eq(EnumSet.of(Rubro.FORESTAL, Rubro.ALIMENTOS)),
                eq("%transportes%"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(empresa), 1));

        Page<ResumenEmpresaDto> pagina = servicio.listar(
            " Transportes ",
            Arrays.asList("forestal", null, " ", "Alimentos"),
            pedido,
            List.of()
        );

        assertEquals(1, pagina.totalElements());
        assertEquals(empresa.getId(), pagina.content().get(0).id());
        assertEquals("Transportes SA", pagina.content().get(0).nombre());
        assertEquals("OTRO", pagina.content().get(0).rubro());
    }

    @Test
    void listarSinRubrosNoFiltraPorRubro() {
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.empresaRepositorio.todas(
                eq(EnumSet.allOf(Rubro.class)),
                eq("%"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(), 0));

        assertEquals(
            0,
            servicio.listar(null, null, pedido, List.of()).totalElements()
        );
        assertEquals(
            0,
            servicio
                .listar(null, List.of(" "), pedido, List.of())
                .totalElements()
        );
    }

    @Test
    void listarRechazaUnRubroInexistente() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listar(
                    null,
                    List.of("PESCA"),
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.RUBRO_INVALIDO, e.codigo());
        verify(servicio.empresaRepositorio, never()).todas(
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void codigoCoincideEsFalsoSiFaltaAlguno() {
        assertFalse(EmpresaServicio.codigoCoincide(null, "ABC"));
        assertFalse(EmpresaServicio.codigoCoincide("ABC", null));
    }

    @Test
    void listarTodasDevuelveLasEmpresasQueDaElRepositorio() {
        empresa.setNombre("Transportes SA");
        when(servicio.empresaRepositorio.sinPaginar(true)).thenReturn(
            List.of(empresa)
        );

        List<ResumenEmpresaDto> empresas = servicio.listarTodas(true);

        assertEquals(1, empresas.size());
        assertEquals(empresa.getId(), empresas.get(0).id());
        assertEquals("Transportes SA", empresas.get(0).nombre());
        verify(servicio.empresaRepositorio, never()).sinPaginar(false);
    }

    @Test
    void eliminarEmpresaLaDaDeBajaSinBorrarNada() {
        servicio.reloj = Clock.fixed(BAJA, ZoneOffset.UTC);

        servicio.eliminarEmpresa(empresa.getId());

        assertEquals(BAJA, empresa.getFechaBaja());
        verify(servicio.empresaRepositorio).update(empresa);
        verify(servicio.empresaRepositorio, never()).delete(any());
        verifyNoInteractions(
            servicio.permisoRepositorio,
            servicio.servicioArchivos
        );
    }

    @Test
    void eliminarUnaEmpresaYaDadaDeBajaConservaLaFechaOriginal() {
        empresa.setFechaBaja(BAJA);

        servicio.eliminarEmpresa(empresa.getId());

        assertEquals(BAJA, empresa.getFechaBaja());
        verify(servicio.empresaRepositorio, never()).update(any());
    }

    @Test
    void elDetalleInformaLaFechaDeBaja() {
        empresa.setFechaBaja(BAJA);

        assertEquals(BAJA, servicio.obtener(empresa.getId()).fechaBaja());
    }

    @Test
    void noSeModificaUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(BAJA);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.modificarEmpresa(
                empresa.getId(),
                modificacion("456", "otro")
            )
        );

        assertEquals(CodigoError.EMPRESA_DADA_DE_BAJA, e.codigo());
        verify(servicio.empresaRepositorio, never()).update(any());
    }

    @Test
    void noSeCarganPermisosEnUnaEmpresaDadaDeBaja() {
        comoEncargado(true);
        empresa.setFechaBaja(BAJA);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearPermiso(empresa.getId(), DATOS, SUBIDO)
        );

        assertEquals(CodigoError.EMPRESA_DADA_DE_BAJA, e.codigo());
        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.permisoRepositorio, never()).insert(any());
    }

    @Test
    void obtenerIncluyeLosPermisosConLaUrlDeSuArchivo() {
        Permiso conArchivo = permiso("ABC123");
        Permiso sinArchivo = permiso("XYZ789");
        permisosDeLaEmpresa(conArchivo, sinArchivo);
        adjuntosDe(conArchivo, sinArchivo);

        DetalleEmpresaDto detalle = servicio.obtener(empresa.getId());

        assertEquals(2, detalle.permisos().size());
        DetallePermisoDto primero = detalle.permisos().get(0);
        assertEquals(conArchivo.getId(), primero.id());
        assertEquals("ABC123", primero.codigoValidacion());
        assertEquals("permiso.pdf", primero.nombreArchivo());
        assertEquals(URL_ARCHIVO, primero.urlArchivo());
        DetallePermisoDto segundo = detalle.permisos().get(1);
        assertEquals(sinArchivo.getId(), segundo.id());
        assertNull(segundo.nombreArchivo());
        assertNull(segundo.urlArchivo());
    }

    @Test
    void obtenerSinPermisosDevuelveLaListaVacia() {
        DetalleEmpresaDto detalle = servicio.obtener(empresa.getId());

        assertTrue(detalle.permisos().isEmpty());
        verify(servicio.servicioArchivos, never()).url(any());
    }

    @Test
    void modificarEmpresaIncluyeLosPermisos() {
        Permiso permiso = permiso("ABC123");
        permisosDeLaEmpresa(permiso);
        adjuntosDe(permiso);
        when(servicio.empresaRepositorio.update(empresa)).thenReturn(empresa);

        DetalleEmpresaDto detalle = servicio.modificarEmpresa(
            empresa.getId(),
            new ModificarEmpresaDto(
                "Nueva",
                "Nueva SA",
                "123",
                "Calle 1",
                "otro"
            )
        );

        assertEquals("Nueva", detalle.nombre());
        assertEquals(URL_ARCHIVO, detalle.permisos().get(0).urlArchivo());
    }

    @Test
    void elEncargadoVeSuEmpresa() {
        encargadoQueGestiona(true);

        assertEquals(empresa.getId(), servicio.obtener(empresa.getId()).id());
    }

    @Test
    void elEncargadoNoVeEmpresasAjenas() {
        encargadoQueGestiona(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtener(empresa.getId())
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void funcionariosYAutoridadesVenCualquierEmpresa() {
        // sin el rol de encargado no se controla a quien pertenece
        assertEquals(empresa.getId(), servicio.obtener(empresa.getId()).id());
        verifyNoInteractions(servicio.accesoEmpresa);
    }

    @Test
    void elEncargadoModificaSuEmpresaSinCambiarElRubro() {
        encargadoQueGestiona(true);
        when(servicio.empresaRepositorio.update(empresa)).thenReturn(empresa);

        DetalleEmpresaDto detalle = servicio.modificarEmpresa(
            empresa.getId(),
            modificacion(" 456 ", "otro")
        );

        assertEquals("Nueva", detalle.nombre());
        assertEquals("456", detalle.numero());
        verify(servicio.empresaRepositorio).existeNumeroEnOtra(
            "456",
            empresa.getId()
        );
    }

    @Test
    void elEncargadoNoPuedeCambiarElRubro() {
        encargadoQueGestiona(true);

        AccesoDenegadoException e = assertThrows(
            AccesoDenegadoException.class,
            () ->
                servicio.modificarEmpresa(
                    empresa.getId(),
                    modificacion("456", "forestal")
                )
        );

        assertEquals(CodigoError.OPERACION_NO_PERMITIDA, e.codigo());
        assertEquals(Rubro.OTRO, empresa.getRubro());
        verify(servicio.empresaRepositorio, never()).update(any());
    }

    @Test
    void elEncargadoNoModificaEmpresasAjenas() {
        encargadoQueGestiona(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.modificarEmpresa(
                    empresa.getId(),
                    modificacion("456", "otro")
                )
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.empresaRepositorio, never()).update(any());
    }

    @Test
    void elFuncionarioPuedeCambiarElRubro() {
        when(servicio.empresaRepositorio.update(empresa)).thenReturn(empresa);

        DetalleEmpresaDto detalle = servicio.modificarEmpresa(
            empresa.getId(),
            modificacion("456", "forestal")
        );

        assertEquals("FORESTAL", detalle.rubro());
    }

    @Test
    void modificarRechazaElNumeroDeOtraEmpresa() {
        when(
            servicio.empresaRepositorio.existeNumeroEnOtra(
                "456",
                empresa.getId()
            )
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.modificarEmpresa(
                empresa.getId(),
                modificacion("456", "otro")
            )
        );

        assertEquals(CodigoError.NUMERO_EMPRESA_EN_USO, e.codigo());
        verify(servicio.empresaRepositorio, never()).update(any());
    }

    @Test
    void crearEmpresaNoTienePermisos() {
        insertarEmpresas();

        DetalleEmpresaDto detalle = servicio.crearEmpresa(alta("123", CI));

        assertTrue(detalle.permisos().isEmpty());
        verifyNoInteractions(servicio.permisoRepositorio);
    }

    @Test
    void crearEmpresaAsociaAlEncargadoDeLaCedulaNormalizada() {
        insertarEmpresas();

        DetalleEmpresaDto detalle = servicio.crearEmpresa(alta("123", CI));

        assertEquals("Nueva", detalle.nombre());
        assertEquals("OTRO", detalle.rubro());
        verify(servicio.usuarioServicio).agregarEncargado(
            "12345678",
            detalle.id()
        );
    }

    @Test
    void crearEmpresaGuardaElNumeroSinEspacios() {
        insertarEmpresas();

        DetalleEmpresaDto detalle = servicio.crearEmpresa(alta(" 123 ", CI));

        assertEquals("123", detalle.numero());
        verify(servicio.empresaRepositorio).existeNumero("123");
    }

    @Test
    void crearEmpresaRechazaUnNumeroYaRegistrado() {
        when(servicio.empresaRepositorio.existeNumero("123")).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearEmpresa(alta("123", CI))
        );

        assertEquals(CodigoError.NUMERO_EMPRESA_EN_USO, e.codigo());
        verifyNoInteractions(servicio.usuarioServicio);
        verify(servicio.empresaRepositorio, never()).insert(any());
    }

    @Test
    void crearEmpresaRechazaUnaCedulaConFormatoInvalido() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.crearEmpresa(alta("123", "12-34"))
        );

        assertEquals(CodigoError.CI_INVALIDA, e.codigo());
        verifyNoInteractions(servicio.usuarioServicio);
        verify(servicio.empresaRepositorio, never()).insert(any());
    }

    @Test
    void siFallaElAltaDelEncargadoLaExcepcionRevierteLaEmpresa() {
        insertarEmpresas();
        when(
            servicio.usuarioServicio.agregarEncargado(eq("12345678"), any())
        ).thenThrow(
            new ValidacionNegocioException(
                CodigoError.PERSONA_NO_ENCONTRADA,
                "La PDI no tiene registrada la cedula"
            )
        );

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.crearEmpresa(alta("123", CI))
        );

        // la transaccion del EJB se revierte al propagarse la excepcion
        assertEquals(CodigoError.PERSONA_NO_ENCONTRADA, e.codigo());
    }

    private static ModificarEmpresaDto modificacion(
        String numero,
        String rubro
    ) {
        return new ModificarEmpresaDto(
            "Nueva",
            "Nueva SA",
            numero,
            "Calle 1",
            rubro
        );
    }

    /** El caller tiene el rol de encargado y gestiona (o no) la empresa. */
    private void encargadoQueGestiona(boolean gestiona) {
        when(
            servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)
        ).thenReturn(true);
        comoEncargado(gestiona);
    }

    private static CrearEmpresaDto alta(String numero, String ci) {
        return new CrearEmpresaDto(
            "Nueva",
            "Nueva SA",
            numero,
            "Calle 1",
            "otro",
            ci
        );
    }

    private void insertarEmpresas() {
        when(servicio.empresaRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
    }

    private static Permiso permiso(String codigo) {
        Permiso permiso = conId(new Permiso());
        permiso.setCodigoValidacion(codigo);
        return permiso;
    }

    /** Los permisos que el repositorio da para la empresa. */
    private void permisosDeLaEmpresa(Permiso... permisos) {
        when(
            servicio.permisoRepositorio.porEmpresa(empresa.getId())
        ).thenReturn(List.of(permisos));
    }

    /** Un permiso que el repositorio encuentra como de la empresa. */
    private void permisoDeLaEmpresa(Permiso permiso) {
        when(
            servicio.permisoRepositorio.deEmpresa(
                permiso.getId(),
                empresa.getId()
            )
        ).thenReturn(Optional.of(permiso));
    }

    /** Adjuntos de esos permisos: solo el primero tiene archivo. */
    private void adjuntosDe(Permiso... permisos) {
        Archivo archivo = conId(new Archivo());
        archivo.setNombre("permiso.pdf");
        when(
            servicio.servicioArchivos.adjuntos(
                Permiso.ADJUNTO_ARCHIVO,
                permisos
            )
        ).thenReturn(
            Adjuntos.vacio().con(
                permisos[0],
                Permiso.ADJUNTO_ARCHIVO,
                archivo,
                URL_ARCHIVO
            )
        );
    }

    private void comoEncargado(boolean gestiona) {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            gestiona
        );
    }

    private void archivoSubidoDeTipo(String tipoMime) {
        when(
            servicio.servicioArchivos.reemplazar(any(), anyString(), any())
        ).thenAnswer(i -> {
            Archivo archivo = new Archivo();
            archivo.setNombre(((ArchivoSubido) i.getArgument(2)).nombre());
            archivo.setTipoMime(tipoMime);
            return archivo;
        });
        when(servicio.servicioArchivos.url(any())).thenReturn(URL_ARCHIVO);
    }
}
