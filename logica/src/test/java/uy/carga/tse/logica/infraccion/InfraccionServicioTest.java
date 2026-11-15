package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.data.exceptions.OptimisticLockingFailureException;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import jakarta.ejb.SessionContext;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.AutorDto;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;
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
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.mensajeria.ColaMensajes;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.notificacion.NotificacionServicioLocal;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.usuario.UsuarioRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

class InfraccionServicioTest {

    private static final Instant AHORA = Instant.parse("2026-10-12T15:00:00Z");
    private static final Duration PLAZO = Duration.ofDays(5);
    private static final String CLAVE =
        "EXCESO_DE_CARGA_EXPLICITO:SAB1234:pesaje-1";

    private final InfraccionServicio servicio = new InfraccionServicio();
    private final MutableClock reloj = new MutableClock(AHORA);
    private final Empresa empresa = conId(new Empresa());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final Usuario usuario = conId(new Usuario());
    private Infraccion infraccion;

    @BeforeEach
    void preparar() {
        servicio.infraccionRepositorio = mock(InfraccionRepositorio.class);
        servicio.descargoRepositorio = mock(DescargoRepositorio.class);
        servicio.resolucionRepositorio = mock(ResolucionRepositorio.class);
        servicio.auditoriaRepositorio = mock(
            AuditoriaInfraccionRepositorio.class
        );
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        servicio.usuarioRepositorio = mock(UsuarioRepositorio.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        servicio.infraccionMapper = new InfraccionMapperImpl();
        servicio.contexto = mock(SessionContext.class);
        servicio.notificacionServicio = mock(NotificacionServicioLocal.class);
        servicio.colaMensajes = mock(ColaMensajes.class);
        // Sin iniciar: sin certificado, las actas salen sin firma
        servicio.firmaActas = new FirmaActas();
        servicio.reloj = reloj;

        empresa.setNombre("Transportes del Este");
        vehiculo.setEmpresa(empresa);
        vehiculo.setMatricula("SAB1234");
        vehiculo.setCapacidad(new BigDecimal("28000"));
        usuario.setNombre("Ana");
        usuario.setApellido("Perez");
        usuario.setCi("12345678");

        infraccion = conId(new Infraccion());
        infraccion.setTipo(TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO);
        infraccion.setClaveHecho(CLAVE);
        infraccion.setEmpresa(empresa);
        infraccion.setVehiculo(vehiculo);

        Principal caller = () -> usuario.getId().toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setPeriodoDescargo(PLAZO);
        when(servicio.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );
        when(servicio.empresaRepositorio.findById(empresa.getId())).thenReturn(
            Optional.of(empresa)
        );
        when(
            servicio.vehiculoRepositorio.findById(vehiculo.getId())
        ).thenReturn(Optional.of(vehiculo));
        when(servicio.infraccionRepositorio.idPorClaveHecho(any())).thenReturn(
            Optional.empty()
        );
        when(servicio.infraccionRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(
            servicio.infraccionRepositorio.conDetalle(infraccion.getId())
        ).thenReturn(Optional.of(infraccion));
        when(servicio.descargoRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.resolucionRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
    }

    // ---- registrar ----

    @Test
    void registraLaInfraccionAuditaYLaNotificaEnLaMismaTransaccion() {
        Map<String, Object> evidencia = Map.of(
            "pesoRegistrado",
            40000,
            "capacidad",
            28000
        );

        ResultadoInfraccion resultado = servicio.registrar(
            new NuevaInfraccion(
                TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                empresa.getId(),
                vehiculo.getId(),
                CLAVE,
                evidencia
            )
        );
        UUID id = resultado.id();

        assertNotNull(id);
        assertTrue(resultado.nueva());
        verify(servicio.infraccionRepositorio).insert(
            argThat(
                (Infraccion i) ->
                    i.getEstado() == EstadoInfraccion.NOTIFICADA &&
                    AHORA.plus(PLAZO).equals(i.getLimiteDescargo()) &&
                    i.getTipo() == TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO &&
                    CLAVE.equals(i.getClaveHecho()) &&
                    i.getEmpresa() == empresa &&
                    i.getVehiculo() == vehiculo &&
                    evidencia.equals(i.getEvidencia())
            )
        );
        verify(servicio.auditoriaRepositorio).registrar(
            any(Infraccion.class),
            eq(AccionInfraccion.DETECCION),
            isNull(),
            eq(EstadoInfraccion.NOTIFICADA),
            isNull(),
            eq(AHORA)
        );
        verify(servicio.notificacionServicio).notificarNueva(
            argThat((Infraccion i) -> id.equals(i.getId()))
        );
    }

    @Test
    void sinConfiguracionNoRegistraNada() {
        when(servicio.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.CONFIGURACION_NO_ENCONTRADA,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                        empresa.getId(),
                        vehiculo.getId(),
                        CLAVE,
                        Map.of()
                    )
                )
        );

        verify(servicio.infraccionRepositorio, never()).insert(any());
        verify(servicio.notificacionServicio, never()).notificarNueva(any());
    }

    @Test
    void tomaLaEmpresaDelVehiculoSiNoSeIndica() {
        servicio.registrar(
            new NuevaInfraccion(
                TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
                null,
                vehiculo.getId(),
                "VEHICULO_SIN_HABILITACION_VIGENTE:SAB1234:2026-10-12",
                Map.of()
            )
        );

        verify(servicio.infraccionRepositorio).insert(
            argThat((Infraccion i) -> i.getEmpresa() == empresa)
        );
    }

    @Test
    void noDuplicaElCasoSiElHechoYaFueRegistrado() {
        when(servicio.infraccionRepositorio.idPorClaveHecho(CLAVE)).thenReturn(
            Optional.of(infraccion.getId())
        );

        ResultadoInfraccion resultado = servicio.registrar(
            new NuevaInfraccion(
                TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                empresa.getId(),
                vehiculo.getId(),
                CLAVE,
                Map.of()
            )
        );

        assertEquals(infraccion.getId(), resultado.id());
        assertFalse(resultado.nueva());
        verify(servicio.infraccionRepositorio, never()).insert(any());
        verify(servicio.notificacionServicio, never()).notificarNueva(any());
    }

    @Test
    void rechazaUnVehiculoDeOtraEmpresa() {
        Empresa otra = conId(new Empresa());
        when(servicio.empresaRepositorio.findById(otra.getId())).thenReturn(
            Optional.of(otra)
        );

        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                        otra.getId(),
                        vehiculo.getId(),
                        CLAVE,
                        Map.of()
                    )
                )
        );
        verify(servicio.infraccionRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnaInfraccionSinClaveDeHecho() {
        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        empresa.getId(),
                        null,
                        " ",
                        Map.of()
                    )
                )
        );
    }

    @Test
    void rechazaUnaInfraccionSinEmpresaNiVehiculo() {
        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        null,
                        null,
                        "VIAJE_SIN_GUIA:x",
                        Map.of()
                    )
                )
        );
    }

    @Test
    void registraUnaInfraccionDeLaEmpresaSinVehiculo() {
        ResultadoInfraccion resultado = servicio.registrar(
            new NuevaInfraccion(
                TipoInfraccion.VIAJE_SIN_GUIA,
                empresa.getId(),
                null,
                "VIAJE_SIN_GUIA:x",
                Map.of()
            )
        );

        assertTrue(resultado.nueva());
        verify(servicio.vehiculoRepositorio, never()).findById(any());
        verify(servicio.infraccionRepositorio).insert(
            argThat(
                (Infraccion i) ->
                    i.getEmpresa() == empresa && i.getVehiculo() == null
            )
        );
    }

    @Test
    void rechazaUnVehiculoInexistente() {
        UUID vehiculoId = UUID.randomUUID();
        when(servicio.vehiculoRepositorio.findById(vehiculoId)).thenReturn(
            Optional.empty()
        );

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.VEHICULO_NO_ENCONTRADO,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                        null,
                        vehiculoId,
                        CLAVE,
                        Map.of()
                    )
                )
        );
        verify(servicio.infraccionRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnaEmpresaInexistente() {
        UUID empresaId = UUID.randomUUID();
        when(servicio.empresaRepositorio.findById(empresaId)).thenReturn(
            Optional.empty()
        );

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.EMPRESA_NO_ENCONTRADA,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        empresaId,
                        null,
                        "VIAJE_SIN_GUIA:x",
                        Map.of()
                    )
                )
        );
        verify(servicio.infraccionRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnaInfraccionSinTipo() {
        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        null,
                        empresa.getId(),
                        null,
                        "VIAJE_SIN_GUIA:x",
                        Map.of()
                    )
                )
        );
        verify(servicio.infraccionRepositorio, never()).idPorClaveHecho(any());
    }

    @Test
    void rechazaUnaInfraccionConClaveNula() {
        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        empresa.getId(),
                        null,
                        null,
                        Map.of()
                    )
                )
        );
    }

    @Test
    void aceptaUnaClaveDelLargoMaximoYRechazaUnaMasLarga() {
        String maxima = "x".repeat(InfraccionServicio.LARGO_MAXIMO_CLAVE);
        assertTrue(
            servicio
                .registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        empresa.getId(),
                        null,
                        maxima,
                        Map.of()
                    )
                )
                .nueva()
        );

        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DATOS_INVALIDOS,
            () ->
                servicio.registrar(
                    new NuevaInfraccion(
                        TipoInfraccion.VIAJE_SIN_GUIA,
                        empresa.getId(),
                        null,
                        maxima + "x",
                        Map.of()
                    )
                )
        );
    }

    @Test
    void armaLaClaveDelHechoConElTipoYSusPartes() {
        assertEquals(
            "DESVIO_DE_RUTA:SAB1234:42",
            NuevaInfraccion.clave(TipoInfraccion.DESVIO_DE_RUTA, "SAB1234", 42)
        );
    }

    // ---- descargo ----

    @Test
    void presentaElDescargoDentroDelPlazo() {
        comoEncargado();
        notificada(AHORA.plus(PLAZO));

        DetalleInfraccionDto detalle = servicio.presentarDescargo(
            infraccion.getId(),
            new CrearDescargoDto("  La balanza estaba mal calibrada ")
        );

        assertEquals("EN_DESCARGO", detalle.estado());
        assertFalse(detalle.puedePresentarDescargo());
        assertEquals(
            "La balanza estaba mal calibrada",
            detalle.descargo().descripcion()
        );
        assertEquals(
            new AutorDto(usuario.getId(), "Ana", "Perez", "12345678"),
            detalle.descargo().autor()
        );
        verify(servicio.descargoRepositorio).insert(
            argThat(
                (Descargo d) ->
                    d.getInfraccion() == infraccion &&
                    d.getAutor() == usuario &&
                    "La balanza estaba mal calibrada".equals(
                        d.getDescripcion()
                    ) &&
                    d.getFecha() != null
            )
        );
        verify(servicio.infraccionRepositorio).update(infraccion);
        verify(servicio.auditoriaRepositorio).registrar(
            infraccion,
            AccionInfraccion.PRESENTACION_DESCARGO,
            EstadoInfraccion.NOTIFICADA,
            EstadoInfraccion.EN_DESCARGO,
            usuario,
            AHORA
        );
    }

    @Test
    void rechazaElDescargoVencidoElPlazo() {
        comoEncargado();
        notificada(AHORA.minusSeconds(1));

        assertCodigo(
            ConflictoException.class,
            CodigoError.PLAZO_DESCARGO_VENCIDO,
            () ->
                servicio.presentarDescargo(
                    infraccion.getId(),
                    new CrearDescargoDto("tarde")
                )
        );
        verify(servicio.descargoRepositorio, never()).insert(any());
    }

    @Test
    void sinLimiteDeDescargoAceptaElDescargo() {
        comoEncargado();
        notificada(null);

        DetalleInfraccionDto detalle = servicio.presentarDescargo(
            infraccion.getId(),
            new CrearDescargoDto("sin plazo")
        );

        assertEquals("EN_DESCARGO", detalle.estado());
    }

    @Test
    void elDescargoDeUnUsuarioQueYaNoExisteNoSeEncuentra() {
        comoEncargado();
        notificada(AHORA.plus(PLAZO));
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.empty()
        );

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.USUARIO_NO_ENCONTRADO,
            () ->
                servicio.presentarDescargo(
                    infraccion.getId(),
                    new CrearDescargoDto("descargo")
                )
        );
        verify(servicio.descargoRepositorio, never()).insert(any());
    }

    @Test
    void rechazaUnSegundoDescargo() {
        comoEncargado();
        notificada(AHORA.plus(PLAZO));
        infraccion.cambiarEstado(EstadoInfraccion.EN_DESCARGO);

        assertCodigo(
            ConflictoException.class,
            CodigoError.TRANSICION_INFRACCION_INVALIDA,
            () ->
                servicio.presentarDescargo(
                    infraccion.getId(),
                    new CrearDescargoDto("otra vez")
                )
        );
    }

    @Test
    void elDescargoDeOtraEmpresaSeRespondeComoInexistente() {
        notificada(AHORA.plus(PLAZO));

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.INFRACCION_NO_ENCONTRADA,
            () ->
                servicio.presentarDescargo(
                    infraccion.getId(),
                    new CrearDescargoDto("no es mia")
                )
        );
        verify(servicio.descargoRepositorio, never()).insert(any());
    }

    // ---- resolucion ----

    @Test
    void confirmaConElDescargoPresentado() {
        comoFuncionario();
        notificada(AHORA.plus(PLAZO));
        infraccion.cambiarEstado(EstadoInfraccion.EN_DESCARGO);

        DetalleInfraccionDto detalle = servicio.resolver(
            infraccion.getId(),
            new ResolverInfraccionDto("confirmar", " Pesaje oficial valido ")
        );

        assertEquals("CONFIRMADA", detalle.estado());
        assertFalse(detalle.puedeResolver());
        assertEquals("CONFIRMAR", detalle.resolucion().decision());
        assertEquals(
            "Pesaje oficial valido",
            detalle.resolucion().fundamento()
        );
        assertEquals(
            new AutorDto(usuario.getId(), "Ana", "Perez", "12345678"),
            detalle.resolucion().autor()
        );
        verify(servicio.resolucionRepositorio).insert(
            argThat(
                (Resolucion r) ->
                    r.getInfraccion() == infraccion &&
                    r.getAutor() == usuario &&
                    "Pesaje oficial valido".equals(r.getFundamento())
            )
        );
        verify(servicio.auditoriaRepositorio).registrar(
            infraccion,
            AccionInfraccion.CONFIRMACION,
            EstadoInfraccion.EN_DESCARGO,
            EstadoInfraccion.CONFIRMADA,
            usuario,
            AHORA
        );
        verify(servicio.colaMensajes).encolar(
            Topicos.INFRACCION_CONFIRMADA,
            infraccion.getEmpresa().getId().toString(),
            new InfraccionConfirmada(infraccion.getId()).aJson()
        );
    }

    @Test
    void desestimaSinDescargoUnaVezVencidoElPlazo() {
        comoFuncionario();
        notificada(AHORA.minus(Duration.ofHours(1)));

        DetalleInfraccionDto detalle = servicio.resolver(
            infraccion.getId(),
            new ResolverInfraccionDto("DESESTIMAR", "Error de la balanza")
        );

        assertEquals("DESESTIMADA", detalle.estado());
        verify(servicio.auditoriaRepositorio).registrar(
            infraccion,
            AccionInfraccion.DESESTIMACION,
            EstadoInfraccion.NOTIFICADA,
            EstadoInfraccion.DESESTIMADA,
            usuario,
            AHORA
        );
        verify(servicio.colaMensajes, never()).encolar(any(), any(), any());
    }

    @Test
    void noResuelveMientrasCorreElPlazoDeDescargo() {
        comoFuncionario();
        notificada(AHORA.plus(PLAZO));

        assertCodigo(
            ConflictoException.class,
            CodigoError.PLAZO_DESCARGO_VIGENTE,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("CONFIRMAR", "apurado")
                )
        );
        assertEquals(EstadoInfraccion.NOTIFICADA, infraccion.getEstado());
        verify(servicio.resolucionRepositorio, never()).insert(any());
    }

    @Test
    void noVuelveAResolverUnaInfraccionResuelta() {
        comoFuncionario();
        notificada(AHORA.plus(PLAZO));
        infraccion.cambiarEstado(EstadoInfraccion.EN_DESCARGO);
        infraccion.cambiarEstado(EstadoInfraccion.DESESTIMADA);

        assertCodigo(
            ConflictoException.class,
            CodigoError.TRANSICION_INFRACCION_INVALIDA,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("CONFIRMAR", "cambio de idea")
                )
        );
        assertEquals(EstadoInfraccion.DESESTIMADA, infraccion.getEstado());
    }

    @Test
    void soloLosFuncionariosResuelven() {
        comoEncargado();
        notificada(AHORA.minusSeconds(1));

        assertCodigo(
            AccesoDenegadoException.class,
            CodigoError.OPERACION_NO_PERMITIDA,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("CONFIRMAR", "no puedo")
                )
        );
    }

    @Test
    void rechazaUnaDecisionInvalida() {
        comoFuncionario();

        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.DECISION_INVALIDA,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("ARCHIVAR", "x")
                )
        );
    }

    @Test
    void conflictoSiOtraOperacionModificoLaInfraccion() {
        comoFuncionario();
        notificada(AHORA.plus(PLAZO));
        infraccion.cambiarEstado(EstadoInfraccion.EN_DESCARGO);
        doThrow(new OptimisticLockingFailureException("version"))
            .when(servicio.infraccionRepositorio)
            .update(infraccion);

        assertCodigo(
            ConflictoException.class,
            CodigoError.INFRACCION_MODIFICADA,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("CONFIRMAR", "a la vez")
                )
        );
    }

    // ---- consulta ----

    @Test
    void elFuncionarioVeLaAuditoria() {
        comoFuncionario();
        notificada(AHORA.minusSeconds(1));
        when(
            servicio.auditoriaRepositorio.deInfraccion(infraccion.getId())
        ).thenReturn(List.of());

        DetalleInfraccionDto detalle = servicio.obtener(infraccion.getId());

        verify(servicio.auditoriaRepositorio).deInfraccion(infraccion.getId());
        assertTrue(detalle.puedeResolver());
        assertEquals("SAB1234", detalle.matricula());
        assertEquals("Transportes del Este", detalle.empresaNombre());
    }

    @Test
    void elEncargadoNoVeLaAuditoria() {
        comoEncargado();
        notificada(AHORA.plus(PLAZO));

        DetalleInfraccionDto detalle = servicio.obtener(infraccion.getId());

        assertTrue(detalle.auditoria().isEmpty());
        assertTrue(detalle.puedePresentarDescargo());
        assertFalse(detalle.puedeResolver());
        verify(servicio.auditoriaRepositorio, never()).deInfraccion(any());
    }

    @Test
    void elAdministradorVeCualquieraSinAuditoriaNiAcciones() {
        comoAdministrador();
        notificada(AHORA.minus(PLAZO));

        DetalleInfraccionDto detalle = servicio.obtener(infraccion.getId());

        assertTrue(detalle.auditoria().isEmpty());
        assertFalse(detalle.puedePresentarDescargo());
        assertFalse(detalle.puedeResolver());
        verify(servicio.auditoriaRepositorio, never()).deInfraccion(any());
    }

    @Test
    void laAutoridadVeCualquieraSinAuditoriaNiAcciones() {
        comoAutoridad();
        notificada(AHORA.minus(PLAZO));

        DetalleInfraccionDto detalle = servicio.obtener(infraccion.getId());

        assertTrue(detalle.auditoria().isEmpty());
        assertFalse(detalle.puedePresentarDescargo());
        assertFalse(detalle.puedeResolver());
        verify(servicio.auditoriaRepositorio, never()).deInfraccion(any());
    }

    @Test
    void laAutoridadDescargaElActaDeCualquiera() {
        comoAutoridad();
        when(
            servicio.infraccionRepositorio.paraActa(infraccion.getId())
        ).thenReturn(Optional.of(datosActa()));

        assertNotNull(servicio.acta(infraccion.getId()).contenido());
    }

    @Test
    void laAutoridadNoResuelve() {
        comoAutoridad();
        notificada(AHORA.minusSeconds(1));

        assertCodigo(
            AccesoDenegadoException.class,
            CodigoError.OPERACION_NO_PERMITIDA,
            () ->
                servicio.resolver(
                    infraccion.getId(),
                    new ResolverInfraccionDto("CONFIRMAR", "no puedo")
                )
        );
    }

    @Test
    void elAdministradorDescargaElActaDeCualquiera() {
        comoAdministrador();
        when(
            servicio.infraccionRepositorio.paraActa(infraccion.getId())
        ).thenReturn(Optional.of(datosActa()));

        assertNotNull(servicio.acta(infraccion.getId()).contenido());
    }

    @Test
    void laInfraccionDeOtraEmpresaSeRespondeComoInexistente() {
        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.INFRACCION_NO_ENCONTRADA,
            () -> servicio.obtener(infraccion.getId())
        );
    }

    @Test
    void laBandejaFiltraPorEstadoTipoYEmpresa() {
        comoFuncionario();
        PageRequest pedido = PageRequest.ofPage(1);
        FilaInfraccion fila = fila();
        when(
            servicio.infraccionRepositorio.bandeja(
                EstadoInfraccion.NOTIFICADA,
                TipoInfraccion.DESVIO_DE_RUTA,
                empresa.getId(),
                pedido
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(fila), 1));

        Page<ResumenInfraccionDto> pagina = servicio.bandeja(
            " notificada ",
            "desvio_de_ruta",
            empresa.getId(),
            pedido
        );

        assertEquals(1, pagina.totalElements());
        ResumenInfraccionDto resumen = pagina.content().get(0);
        assertEquals(fila.id(), resumen.id());
        assertEquals("DESVIO_DE_RUTA", resumen.tipo());
        assertEquals("NOTIFICADA", resumen.estado());
        assertEquals("SAB1234", resumen.matricula());
    }

    @Test
    void laBandejaSinFiltrosNoRestringe() {
        comoFuncionario();
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.infraccionRepositorio.bandeja(null, null, null, pedido)
        ).thenReturn(new PageRecord<>(pedido, List.of(), 0));

        assertTrue(
            servicio.bandeja(" ", null, null, pedido).content().isEmpty()
        );
    }

    @Test
    void rechazaUnTipoInvalidoEnLaBandeja() {
        comoFuncionario();

        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.TIPO_INFRACCION_INVALIDO,
            () -> servicio.bandeja(null, "RAPIDO", null, null)
        );
    }

    @Test
    void listarDeEmpresaDevuelveLasInfraccionesDeLaEmpresa() {
        PageRequest pedido = PageRequest.ofPage(1);
        FilaInfraccion fila = fila();
        when(
            servicio.infraccionRepositorio.deEmpresa(empresa.getId(), pedido)
        ).thenReturn(new PageRecord<>(pedido, List.of(fila), 1));

        Page<ResumenInfraccionDto> pagina = servicio.listarDeEmpresa(
            empresa.getId(),
            pedido
        );

        verify(servicio.accesoEmpresa).exigirAcceso(empresa.getId());
        assertEquals(fila.id(), pagina.content().get(0).id());
        assertEquals(
            "Transportes del Este",
            pagina.content().get(0).empresaNombre()
        );
    }

    @Test
    void listarDeEmpresaExigeAcceso() {
        doThrow(
            new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada"
            )
        )
            .when(servicio.accesoEmpresa)
            .exigirAcceso(empresa.getId());

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.listarDeEmpresa(empresa.getId(), PageRequest.ofPage(1))
        );
        verify(servicio.infraccionRepositorio, never()).deEmpresa(any(), any());
    }

    @Test
    void laAutoridadTambienVeLaBandeja() {
        comoAutoridad();
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.infraccionRepositorio.bandeja(null, null, null, pedido)
        ).thenReturn(new PageRecord<>(pedido, List.of(), 0));

        assertTrue(
            servicio.bandeja(null, null, null, pedido).content().isEmpty()
        );
    }

    @Test
    void soloLosFuncionariosYLasAutoridadesVenLaBandeja() {
        comoEncargado();

        assertCodigo(
            AccesoDenegadoException.class,
            CodigoError.OPERACION_NO_PERMITIDA,
            () -> servicio.bandeja(null, null, null, null)
        );
    }

    @Test
    void rechazaUnEstadoInvalidoEnLaBandeja() {
        comoFuncionario();

        assertCodigo(
            ValidacionNegocioException.class,
            CodigoError.ESTADO_INFRACCION_INVALIDO,
            () -> servicio.bandeja("ABIERTA", null, null, null)
        );
    }

    @Test
    void elFuncionarioDescargaElActaEnPdf() {
        comoFuncionario();
        when(
            servicio.infraccionRepositorio.paraActa(infraccion.getId())
        ).thenReturn(Optional.of(datosActa()));

        ActaInfraccion acta = servicio.acta(infraccion.getId());

        assertTrue(new String(acta.contenido(), 0, 5).startsWith("%PDF-"));
        assertEquals(
            "acta-infraccion-" +
                infraccion.getId().toString().substring(0, 8) +
                ".pdf",
            acta.nombreArchivo()
        );
    }

    @Test
    void elEncargadoDescargaElActaDeSuEmpresa() {
        comoEncargado();
        when(
            servicio.infraccionRepositorio.paraActa(infraccion.getId())
        ).thenReturn(Optional.of(datosActa()));

        assertNotNull(servicio.acta(infraccion.getId()).contenido());
    }

    @Test
    void elActaDeOtraEmpresaSeRespondeComoInexistente() {
        when(
            servicio.infraccionRepositorio.paraActa(infraccion.getId())
        ).thenReturn(Optional.of(datosActa()));

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.INFRACCION_NO_ENCONTRADA,
            () -> servicio.acta(infraccion.getId())
        );
    }

    @Test
    void elActaDeUnaInfraccionInexistenteNoSeEncuentra() {
        comoFuncionario();
        when(servicio.infraccionRepositorio.paraActa(any())).thenReturn(
            Optional.empty()
        );

        assertCodigo(
            RecursoNoEncontradoException.class,
            CodigoError.INFRACCION_NO_ENCONTRADA,
            () -> servicio.acta(UUID.randomUUID())
        );
    }

    // ---- ayudas ----

    private DatosActaInfraccion datosActa() {
        return new DatosActaInfraccion(
            infraccion.getId(),
            TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
            EstadoInfraccion.NOTIFICADA,
            Map.of("matricula", "SAB1234", "pesoRegistrado", 31000),
            AHORA,
            AHORA.plus(PLAZO),
            empresa.getId(),
            "Transportes del Este",
            "Transportes del Este S.A.",
            "1234",
            "Ruta 8 km 20",
            "SAB1234",
            "Volvo",
            "FH 540",
            null,
            null,
            null,
            null
        );
    }

    private FilaInfraccion fila() {
        return new FilaInfraccion(
            UUID.randomUUID(),
            TipoInfraccion.DESVIO_DE_RUTA,
            EstadoInfraccion.NOTIFICADA,
            empresa.getId(),
            "Transportes del Este",
            vehiculo.getId(),
            "SAB1234",
            AHORA,
            AHORA.plus(PLAZO)
        );
    }

    private void comoEncargado() {
        when(
            servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)
        ).thenReturn(true);
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            true
        );
    }

    private void comoAdministrador() {
        when(servicio.contexto.isCallerInRole(Roles.ADMINISTRADOR)).thenReturn(
            true
        );
    }

    private void comoAutoridad() {
        when(servicio.contexto.isCallerInRole(Roles.AUTORIDAD)).thenReturn(
            true
        );
    }

    private void comoFuncionario() {
        when(servicio.contexto.isCallerInRole(Roles.FUNCIONARIO)).thenReturn(
            true
        );
    }

    private void notificada(Instant limiteDescargo) {
        infraccion.setLimiteDescargo(limiteDescargo);
    }

    private static void assertCodigo(
        Class<? extends ExcepcionNegocio> tipo,
        CodigoError codigo,
        org.junit.jupiter.api.function.Executable accion
    ) {
        ExcepcionNegocio e = assertThrows(tipo, accion);
        assertEquals(codigo, e.codigo());
    }
}
