package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import jakarta.ejb.SessionContext;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.InfraccionRecurrente;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;

class InfraccionRecurrenteServicioTest {

    private static final Instant AHORA = Instant.parse("2026-10-12T15:00:00Z");
    private static final Duration PERIODO = Duration.ofDays(365);
    private static final Instant DESDE = AHORA.minus(PERIODO);
    private static final int MINIMO = 5;
    private static final Set<TipoInfraccion> EXCESOS = Set.of(
        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
        TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO
    );

    private final InfraccionRecurrenteServicio servicio =
        new InfraccionRecurrenteServicio();
    private final Empresa empresa = conId(new Empresa());
    private Infraccion infraccion;

    @BeforeEach
    void preparar() {
        servicio.recurrenteRepositorio = mock(
            InfraccionRecurrenteRepositorio.class
        );
        servicio.infraccionRepositorio = mock(InfraccionRepositorio.class);
        servicio.auditoriaRepositorio = mock(
            AuditoriaInfraccionRepositorio.class
        );
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        servicio.recurrenteMapper = new InfraccionRecurrenteMapperImpl();
        servicio.contexto = mock(SessionContext.class);
        servicio.reloj = new MutableClock(AHORA);

        infraccion = conId(new Infraccion());
        infraccion.setTipo(TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO);
        infraccion.setEmpresa(empresa);
        infraccion.cambiarEstado(EstadoInfraccion.CONFIRMADA);

        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setCantidadInfraccionesRecurrentes(MINIMO);
        configuracion.setPeriodoInfraccionRecurrente(PERIODO);
        when(servicio.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
        when(
            servicio.infraccionRepositorio.conDetalle(infraccion.getId())
        ).thenReturn(Optional.of(infraccion));
        when(servicio.recurrenteRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
    }

    // ---- verificar ----

    @Test
    void creaLaRecurrenteConLasInfraccionesContadas() {
        List<UUID> libres = sinRecurrente(MINIMO);

        servicio.verificar(infraccion.getId());

        verify(servicio.recurrenteRepositorio).insert(
            argThat(
                (InfraccionRecurrente r) ->
                    r.getTipo() ==
                        TipoInfraccionRecurrente.EXCESO_DE_CARGA_RECURRENTE &&
                    r.getEmpresa() == empresa &&
                    AHORA.equals(r.getFecha())
            )
        );
        verify(servicio.infraccionRepositorio).asociarARecurrente(
            any(InfraccionRecurrente.class),
            eq(libres),
            eq(AHORA)
        );
        verify(servicio.auditoriaRepositorio).registrarRecurrente(
            any(InfraccionRecurrente.class),
            eq(AHORA)
        );
    }

    @Test
    void asociaSoloElMinimoConLasMasViejas() {
        List<UUID> libres = sinRecurrente(MINIMO + 2);

        servicio.verificar(infraccion.getId());

        verify(servicio.infraccionRepositorio).asociarARecurrente(
            any(InfraccionRecurrente.class),
            eq(libres.subList(0, MINIMO)),
            eq(AHORA)
        );
    }

    @Test
    void bloqueaLaEmpresaAntesDeContar() {
        sinRecurrente(MINIMO);

        servicio.verificar(infraccion.getId());

        InOrder orden = inOrder(
            servicio.empresaRepositorio,
            servicio.infraccionRepositorio
        );
        orden.verify(servicio.empresaRepositorio).bloquear(empresa.getId());
        orden
            .verify(servicio.infraccionRepositorio)
            .idsSinRecurrente(
                empresa.getId(),
                EXCESOS,
                EstadoInfraccion.CONFIRMADA,
                DESDE
            );
    }

    @Test
    void noCreaLaRecurrenteDebajoDelMinimo() {
        sinRecurrente(MINIMO - 1);

        servicio.verificar(infraccion.getId());

        verify(servicio.recurrenteRepositorio, never()).insert(any());
        verify(servicio.infraccionRepositorio, never()).asociarARecurrente(
            any(),
            any(),
            any()
        );
        verify(servicio.auditoriaRepositorio, never()).registrarRecurrente(
            any(),
            any()
        );
    }

    @Test
    void deshaceSiNoPudoAsociarTodas() {
        sinRecurrente(MINIMO);
        doReturn(MINIMO - 1)
            .when(servicio.infraccionRepositorio)
            .asociarARecurrente(any(), any(), any());

        assertThrows(ConflictoException.class, () ->
            servicio.verificar(infraccion.getId())
        );

        verify(servicio.auditoriaRepositorio, never()).registrarRecurrente(
            any(),
            any()
        );
    }

    @Test
    void ignoraLaInfraccionQueNoEstaConfirmada() {
        Infraccion desestimada = conId(new Infraccion());
        desestimada.setTipo(TipoInfraccion.DESVIO_DE_RUTA);
        desestimada.setEmpresa(empresa);
        desestimada.cambiarEstado(EstadoInfraccion.DESESTIMADA);
        when(
            servicio.infraccionRepositorio.conDetalle(desestimada.getId())
        ).thenReturn(Optional.of(desestimada));

        servicio.verificar(desestimada.getId());

        verify(servicio.empresaRepositorio, never()).bloquear(any());
        verify(servicio.recurrenteRepositorio, never()).insert(any());
    }

    @Test
    void ignoraLaInfraccionInexistente() {
        UUID id = UUID.randomUUID();
        when(servicio.infraccionRepositorio.conDetalle(id)).thenReturn(
            Optional.empty()
        );

        servicio.verificar(id);

        verify(servicio.recurrenteRepositorio, never()).insert(any());
    }

    @Test
    void sinConfiguracionFallaParaQueSeReintente() {
        when(servicio.configuracionRepositorio.actual()).thenReturn(
            Optional.empty()
        );

        var e = assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.verificar(infraccion.getId())
        );

        assertEquals(CodigoError.CONFIGURACION_NO_ENCONTRADA, e.codigo());
        verify(servicio.empresaRepositorio, never()).bloquear(any());
        verify(servicio.recurrenteRepositorio, never()).insert(any());
    }

    @Test
    void propagaElErrorParaQueSeReintente() {
        sinRecurrente(MINIMO);
        doThrow(new IllegalStateException("base caida"))
            .when(servicio.recurrenteRepositorio)
            .insert(any());

        assertThrows(IllegalStateException.class, () ->
            servicio.verificar(infraccion.getId())
        );

        verify(servicio.auditoriaRepositorio, never()).registrarRecurrente(
            any(),
            any()
        );
    }

    // ---- listar ----

    @Test
    void laAutoridadTambienLista() {
        when(servicio.contexto.isCallerInRole(Roles.AUTORIDAD)).thenReturn(
            true
        );
        PageRequest pagina = PageRequest.ofPage(1);
        when(
            servicio.recurrenteRepositorio.listado(null, null, pagina)
        ).thenReturn(new PageRecord<>(pagina, List.of(), 0));

        assertEquals(List.of(), servicio.listar(null, null, pagina).content());
    }

    @Test
    void soloLosFuncionariosYLasAutoridadesListan() {
        AccesoDenegadoException e = assertThrows(
            AccesoDenegadoException.class,
            () -> servicio.listar(null, null, PageRequest.ofPage(1))
        );
        assertEquals(CodigoError.OPERACION_NO_PERMITIDA, e.codigo());
    }

    @Test
    void rechazaUnTipoInvalido() {
        when(servicio.contexto.isCallerInRole(Roles.FUNCIONARIO)).thenReturn(
            true
        );

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.listar("EXCESO", null, PageRequest.ofPage(1))
        );
        assertEquals(CodigoError.TIPO_INFRACCION_INVALIDO, e.codigo());
    }

    @Test
    void listaCadaRecurrenteConSusInfracciones() {
        when(servicio.contexto.isCallerInRole(Roles.FUNCIONARIO)).thenReturn(
            true
        );
        UUID conInfracciones = UUID.randomUUID();
        UUID sinInfracciones = UUID.randomUUID();
        UUID primera = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        PageRequest pagina = PageRequest.ofPage(1);
        when(
            servicio.recurrenteRepositorio.listado(null, null, pagina)
        ).thenReturn(
            new PageRecord<>(
                pagina,
                List.of(fila(conInfracciones), fila(sinInfracciones)),
                2
            )
        );
        when(
            servicio.infraccionRepositorio.deRecurrentes(
                List.of(conInfracciones, sinInfracciones)
            )
        ).thenReturn(
            List.of(
                new InfraccionDeRecurrente(conInfracciones, primera),
                new InfraccionDeRecurrente(conInfracciones, segunda)
            )
        );

        List<ResumenInfraccionRecurrenteDto> resumenes = servicio
            .listar(null, null, pagina)
            .content();

        assertEquals(
            List.of(primera, segunda),
            resumenes.get(0).infracciones()
        );
        assertEquals(List.of(), resumenes.get(1).infracciones());
        assertEquals("EXCESO_DE_CARGA_RECURRENTE", resumenes.get(0).tipo());
    }

    private FilaInfraccionRecurrente fila(UUID id) {
        return new FilaInfraccionRecurrente(
            id,
            TipoInfraccionRecurrente.EXCESO_DE_CARGA_RECURRENTE,
            empresa.getId(),
            "Transportes del Este",
            AHORA
        );
    }

    /**
     * Ids de esa cantidad de infracciones confirmadas de la empresa sin
     * recurrente, de la mas vieja a la mas reciente. Por defecto se asocian
     * todas las que se pidan.
     */
    private List<UUID> sinRecurrente(int cantidad) {
        List<UUID> ids = IntStream.range(0, cantidad)
            .mapToObj(i -> UUID.randomUUID())
            .toList();
        when(
            servicio.infraccionRepositorio.idsSinRecurrente(
                empresa.getId(),
                EXCESOS,
                EstadoInfraccion.CONFIRMADA,
                DESDE
            )
        ).thenReturn(ids);
        when(
            servicio.infraccionRepositorio.asociarARecurrente(
                any(),
                any(),
                any()
            )
        ).thenAnswer(i -> ((List<?>) i.getArgument(1)).size());
        return ids;
    }
}
