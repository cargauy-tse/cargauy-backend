package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.data.page.PageRequest;
import jakarta.data.page.impl.PageRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.DetalleAuditoriaInfraccionDto;
import uy.carga.tse.datatypes.infraccion.FiltroAuditoriaParams;
import uy.carga.tse.datatypes.infraccion.ResumenAuditoriaInfraccionDto;
import uy.carga.tse.entidades.enums.AccionInfraccion;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

class AuditoriaInfraccionServicioTest {

    private static final PageRequest PAGINA = PageRequest.ofPage(1, 20, true);
    private static final UUID EMPRESA = UUID.randomUUID();

    private final AuditoriaInfraccionServicio servicio =
        new AuditoriaInfraccionServicio();

    @BeforeEach
    void preparar() {
        servicio.auditoriaRepositorio = mock(
            AuditoriaInfraccionRepositorio.class
        );
        servicio.auditoriaMapper = new AuditoriaInfraccionMapperImpl();
    }

    @Test
    void listaConElPeriodoEnHoraDeUruguayYHastaInclusive() {
        FiltroAuditoriaParams filtro = filtro(
            "confirmacion",
            "2026-10-01",
            "2026-10-31"
        );
        when(
            servicio.auditoriaRepositorio.listar(
                AccionInfraccion.CONFIRMACION,
                EMPRESA,
                Instant.parse("2026-10-01T03:00:00Z"),
                Instant.parse("2026-11-01T03:00:00Z"),
                PAGINA
            )
        ).thenReturn(new PageRecord<>(PAGINA, List.of(deInfraccion()), 1));

        List<ResumenAuditoriaInfraccionDto> filas = servicio
            .listar(filtro, PAGINA)
            .content();

        assertEquals(1, filas.size());
        assertEquals("CONFIRMACION", filas.get(0).accion());
        assertEquals("DESVIO_DE_RUTA", filas.get(0).tipo());
        assertEquals("Ana Perez", filas.get(0).usuarioNombre());
    }

    @Test
    void listaSinFiltros() {
        when(
            servicio.auditoriaRepositorio.listar(
                null,
                null,
                AuditoriaInfraccionServicio.SIN_DESDE,
                AuditoriaInfraccionServicio.SIN_HASTA,
                PAGINA
            )
        ).thenReturn(new PageRecord<>(PAGINA, List.of(deRecurrente()), 1));

        ResumenAuditoriaInfraccionDto fila = servicio
            .listar(new FiltroAuditoriaParams(), PAGINA)
            .content()
            .get(0);

        assertEquals("DESVIO_DE_RUTA_RECURRENTE", fila.tipo());
        assertNull(fila.infraccionId());
        assertNull(fila.usuarioNombre());
    }

    @Test
    void rechazaUnPeriodoInvertido() {
        FiltroAuditoriaParams filtro = filtro(null, "2026-10-31", "2026-10-01");

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.listar(filtro, PAGINA)
        );

        assertEquals(CodigoError.RANGO_FECHAS_INVALIDO, e.codigo());
        verify(servicio.auditoriaRepositorio, never()).listar(
            any(),
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void rechazaUnaFechaMalFormada() {
        FiltroAuditoriaParams filtro = filtro(null, "31/10/2026", null);

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.listar(filtro, PAGINA)
        );

        assertEquals(CodigoError.FECHA_INVALIDA, e.codigo());
    }

    @Test
    void rechazaUnaAccionInexistente() {
        FiltroAuditoriaParams filtro = filtro("BORRADO", null, null);

        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.listar(filtro, PAGINA)
        );

        assertEquals(CodigoError.ACCION_AUDITORIA_INVALIDA, e.codigo());
    }

    @Test
    void obtieneElDetalleConSuCaso() {
        FilaAuditoriaInfraccion fila = deInfraccion();
        when(servicio.auditoriaRepositorio.conDetalle(fila.id())).thenReturn(
            Optional.of(fila)
        );

        DetalleAuditoriaInfraccionDto detalle = servicio.obtener(fila.id());

        assertEquals("EN_DESCARGO", detalle.estadoAnterior());
        assertEquals("CONFIRMADA", detalle.estadoNuevo());
        assertEquals("CONFIRMADA", detalle.estadoInfraccion());
        assertEquals("SBC1234", detalle.matricula());
        assertEquals("Ana Perez", detalle.usuarioNombre());
    }

    @Test
    void fallaSiElRegistroNoExiste() {
        UUID id = UUID.randomUUID();
        when(servicio.auditoriaRepositorio.conDetalle(id)).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtener(id)
        );

        assertEquals(CodigoError.AUDITORIA_NO_ENCONTRADA, e.codigo());
    }

    private static FiltroAuditoriaParams filtro(
        String accion,
        String desde,
        String hasta
    ) {
        FiltroAuditoriaParams filtro = new FiltroAuditoriaParams();
        filtro.setAccion(accion);
        filtro.setEmpresaId(EMPRESA);
        filtro.setDesde(desde);
        filtro.setHasta(hasta);
        return filtro;
    }

    private static FilaAuditoriaInfraccion deInfraccion() {
        return new FilaAuditoriaInfraccion(
            UUID.randomUUID(),
            Instant.parse("2026-10-20T14:00:00Z"),
            AccionInfraccion.CONFIRMACION,
            EstadoInfraccion.EN_DESCARGO,
            EstadoInfraccion.CONFIRMADA,
            UUID.randomUUID(),
            TipoInfraccion.DESVIO_DE_RUTA,
            EstadoInfraccion.CONFIRMADA,
            null,
            null,
            EMPRESA,
            "Transportes Sur",
            "SBC1234",
            UUID.randomUUID(),
            "Ana",
            "Perez"
        );
    }

    private static FilaAuditoriaInfraccion deRecurrente() {
        return new FilaAuditoriaInfraccion(
            UUID.randomUUID(),
            Instant.parse("2026-10-20T14:00:00Z"),
            AccionInfraccion.DETECCION_RECURRENTE,
            null,
            null,
            null,
            null,
            null,
            UUID.randomUUID(),
            TipoInfraccionRecurrente.DESVIO_DE_RUTA_RECURRENTE,
            EMPRESA,
            "Transportes Sur",
            null,
            null,
            null,
            null
        );
    }
}
