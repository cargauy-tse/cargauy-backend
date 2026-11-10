package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.data.Sort;
import jakarta.json.bind.Jsonb;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.EntityPart;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Providers;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.FiltroGuiaParams;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.evento.EventoRegistrado;
import uy.carga.tse.logica.evento.EventoViajeServicioLocal;
import uy.carga.tse.logica.guia.GuiaServicioLocal;
import uy.carga.tse.servicios.ConfiguracionJson;
import uy.carga.tse.servicios.JaxRsFalso;

class GuiaResourceTest {

    private static final UUID GUIA = UUID.fromString(
        "00000000-0000-0000-0000-0000000000aa"
    );
    private static final UUID EVENTO = UUID.fromString(
        "00000000-0000-0000-0000-000000000001"
    );
    private static final String JSON_INCIDENTE =
        "{\"tipo\":\"INCIDENTE\"," +
        "\"id\":\"" +
        EVENTO +
        "\"," +
        "\"timestamp\":\"2026-10-16T15:00:00Z\"," +
        "\"descripcion\":\"Pinchadura\"}";

    private final Jsonb jsonb = new ConfiguracionJson().getContext(
        Object.class
    );
    private final GuiaResource recurso = new GuiaResource();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.guiaServicio = mock(GuiaServicioLocal.class);
        recurso.eventoServicio = mock(EventoViajeServicioLocal.class);
        recurso.validador = mock(Validator.class);
        recurso.uriInfo = Recursos.uriInfo("/guias");
        recurso.providers = mock(Providers.class);
        when(
            recurso.providers.getContextResolver(
                Jsonb.class,
                MediaType.APPLICATION_JSON_TYPE
            )
        ).thenReturn(new ConfiguracionJson());
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private static EntityPart parte(String nombre, String archivo, String c) {
        EntityPart parte = mock(EntityPart.class);
        when(parte.getName()).thenReturn(nombre);
        when(parte.getFileName()).thenReturn(Optional.ofNullable(archivo));
        when(parte.getContent()).thenReturn(
            new ByteArrayInputStream(c.getBytes(StandardCharsets.UTF_8))
        );
        return parte;
    }

    private static DetalleEventoViajeDto evento() {
        DetalleEventoViajeDto evento = mock(DetalleEventoViajeDto.class);
        when(evento.id()).thenReturn(EVENTO);
        return evento;
    }

    @Test
    void leeElEventoDeLaParteMultipart() {
        CrearEventoViajeDto evento = GuiaResource.leerEvento(
            "{\"tipo\":\"INCIDENTE\"," +
                "\"id\":\"00000000-0000-0000-0000-000000000001\"," +
                "\"timestamp\":\"2026-10-16T15:00:00Z\"," +
                "\"descripcion\":\"Pinchadura\"}",
            jsonb
        ).orElseThrow();

        CrearEventoIncidenteDto incidente = assertInstanceOf(
            CrearEventoIncidenteDto.class,
            evento
        );
        assertEquals("Pinchadura", incidente.descripcion());
    }

    @Test
    void sinEventoOConJsonInvalidoNoDevuelveNada() {
        assertTrue(GuiaResource.leerEvento(null, jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("  ", jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("{no es json", jsonb).isEmpty());
        assertTrue(GuiaResource.leerEvento("null", jsonb).isEmpty());
        assertTrue(
            GuiaResource.leerEvento("{\"tipo\":\"OTRO\"}", jsonb).isEmpty()
        );
    }

    @Test
    void leeLaRutaEsperadaDelAlta() {
        CrearGuiaDto dto = jsonb.fromJson(
            "{\"empresaId\":\"00000000-0000-0000-0000-000000000001\"," +
                "\"rubroCliente\":\"ALIMENTOS\",\"tipoCarga\":\"GENERAL\"," +
                "\"pesoCarga\":15000,\"fecha\":\"2026-10-20\"," +
                "\"origen\":\"Montevideo\",\"destino\":\"Salto\"," +
                "\"ubicacionOrigen\":{\"latitud\":-34.9,\"longitud\":-56.19}," +
                "\"ubicacionDestino\":{\"latitud\":-31.38,\"longitud\":-57.97}," +
                "\"rutaEsperada\":{\"polilinea\":\"_p~iF~ps|U_ulLnnqC\"," +
                "\"distanciaKm\":512.347,\"duracionSegundos\":22140}}",
            CrearGuiaDto.class
        );

        assertEquals(
            new RutaGuiaDto(
                "_p~iF~ps|U_ulLnnqC",
                new BigDecimal("512.347"),
                22140
            ),
            dto.rutaEsperada()
        );
    }

    // ---- endpoints ----

    @Test
    void crearResponde201ConLaUbicacionDeLaGuia() {
        CrearGuiaDto dto = mock(CrearGuiaDto.class);
        DetalleGuiaDto creada = mock(DetalleGuiaDto.class);
        when(creada.id()).thenReturn(GUIA);
        when(recurso.guiaServicio.crearGuia(dto)).thenReturn(creada);

        Response r = recurso.crear(dto);

        assertEquals(201, r.getStatus());
        assertEquals(
            URI.create(Recursos.BASE + "/guias/" + GUIA),
            r.getLocation()
        );
        assertSame(creada, r.getEntity());
    }

    @Test
    void listarTodasPasaLosFiltrosYElOrden() {
        FiltroGuiaParams filtro = new FiltroGuiaParams();
        filtro.setSearch("abc");
        filtro.setEstado(List.of("PENDIENTE"));
        filtro.setRubro(List.of("ALIMENTOS"));
        filtro.setTipoCarga(List.of("GENERAL"));
        ResumenGuiaFuncionarioDto guia = mock(ResumenGuiaFuncionarioDto.class);
        when(
            recurso.guiaServicio.listarTodas(
                eq("abc"),
                eq(List.of("PENDIENTE")),
                eq(List.of("ALIMENTOS")),
                eq(List.of("GENERAL")),
                any(),
                eq(List.of(Sort.desc("fecha")))
            )
        ).thenReturn(Recursos.pagina(List.of(guia)));

        PaginaDto<ResumenGuiaFuncionarioDto> pagina = recurso.listarTodas(
            Recursos.params("fecha,desc"),
            filtro
        );

        assertEquals(List.of(guia), pagina.contenido());
        assertEquals(1, pagina.page());
    }

    @Test
    void listarTodasRechazaOrdenarPorUnCampoNoPermitido() {
        assertThrows(BadRequestException.class, () ->
            recurso.listarTodas(
                Recursos.params("empresa.contrasenia"),
                new FiltroGuiaParams()
            )
        );
        verifyNoInteractions(recurso.guiaServicio);
    }

    @Test
    void listarMiasPasaLosFiltrosDelChofer() {
        UUID empresa = UUID.randomUUID();
        when(
            recurso.guiaServicio.listarMias(
                eq(empresa),
                eq(true),
                eq("2026-10-01"),
                any(),
                eq(List.of())
            )
        ).thenReturn(Recursos.pagina(List.of()));

        PaginaDto<DetalleGuiaDto> pagina = recurso.listarMias(
            empresa,
            true,
            "2026-10-01",
            Recursos.params()
        );

        assertEquals(0, pagina.totalElementos());
    }

    @Test
    void obtenerModificarRutaYEventosDelegan() {
        DetalleGuiaDto guia = mock(DetalleGuiaDto.class);
        RutaGuiaDto ruta = new RutaGuiaDto("abc", BigDecimal.ONE, 60);
        RecorridoGuiaDto recorrido = mock(RecorridoGuiaDto.class);
        ModificarGuiaDto dto = mock(ModificarGuiaDto.class);
        List<DetalleEventoViajeDto> eventos = List.of(evento());
        when(recurso.guiaServicio.obtener(GUIA)).thenReturn(guia);
        when(recurso.guiaServicio.obtenerRuta(GUIA)).thenReturn(ruta);
        when(recurso.guiaServicio.obtenerRecorrido(GUIA)).thenReturn(recorrido);
        when(recurso.guiaServicio.modificarGuia(GUIA, dto)).thenReturn(guia);
        when(recurso.eventoServicio.listar(GUIA)).thenReturn(eventos);

        assertSame(guia, recurso.obtener(GUIA));
        assertSame(ruta, recurso.obtenerRuta(GUIA));
        assertSame(recorrido, recurso.obtenerRecorrido(GUIA));
        assertSame(guia, recurso.modificar(GUIA, dto));
        assertSame(eventos, recurso.listarEventos(GUIA));
    }

    @Test
    void unEventoNuevoResponde201ConSuUbicacion() {
        CrearEventoViajeDto dto = jsonb.fromJson(
            JSON_INCIDENTE,
            CrearEventoViajeDto.class
        );
        DetalleEventoViajeDto evento = evento();
        when(recurso.eventoServicio.registrar(GUIA, dto)).thenReturn(
            new EventoRegistrado(evento, true)
        );

        recurso.uriInfo = Recursos.uriInfo("/guias/" + GUIA + "/eventos");

        Response r = recurso.registrarEvento(GUIA, dto);

        assertEquals(201, r.getStatus());
        assertEquals(
            URI.create(Recursos.BASE + "/guias/" + GUIA + "/eventos/" + EVENTO),
            r.getLocation()
        );
        assertSame(evento, r.getEntity());
    }

    @Test
    void unEventoReenviadoResponde200SinUbicacion() {
        CrearEventoViajeDto dto = jsonb.fromJson(
            JSON_INCIDENTE,
            CrearEventoViajeDto.class
        );
        DetalleEventoViajeDto evento = evento();
        when(recurso.eventoServicio.registrar(GUIA, dto)).thenReturn(
            new EventoRegistrado(evento, false)
        );

        Response r = recurso.registrarEvento(GUIA, dto);

        assertEquals(200, r.getStatus());
        assertNull(r.getLocation());
        assertSame(evento, r.getEntity());
    }

    @Test
    @SuppressWarnings("unchecked")
    void elMultipartRegistraElEventoConSusFotos() throws Exception {
        DetalleEventoViajeDto evento = evento();
        when(
            recurso.eventoServicio.registrar(
                eq(GUIA),
                any(CrearEventoViajeDto.class),
                anyList()
            )
        ).thenReturn(new EventoRegistrado(evento, true));

        Response r = recurso.registrarEventoConArchivos(
            GUIA,
            List.of(
                parte("archivos", "rueda.jpg", "foto1"),
                parte(GuiaResource.PARTE_EVENTO, null, JSON_INCIDENTE),
                parte("otra", "x.txt", "se ignora"),
                parte("archivos", null, "foto2")
            )
        );

        assertEquals(201, r.getStatus());
        ArgumentCaptor<CrearEventoViajeDto> dto = ArgumentCaptor.forClass(
            CrearEventoViajeDto.class
        );
        ArgumentCaptor<List<ArchivoSubido>> archivos = ArgumentCaptor.forClass(
            List.class
        );
        verify(recurso.eventoServicio).registrar(
            eq(GUIA),
            dto.capture(),
            archivos.capture()
        );
        CrearEventoIncidenteDto incidente = assertInstanceOf(
            CrearEventoIncidenteDto.class,
            dto.getValue()
        );
        assertEquals(
            Instant.parse("2026-10-16T15:00:00Z"),
            incidente.timestamp()
        );
        assertEquals(2, archivos.getValue().size());
        assertEquals("rueda.jpg", archivos.getValue().get(0).nombre());
        assertNull(archivos.getValue().get(1).nombre());
        InputStream foto2 = archivos.getValue().get(1).contenido();
        assertEquals(
            "foto2",
            new String(foto2.readAllBytes(), StandardCharsets.UTF_8)
        );
    }

    @Test
    void elMultipartSinParteEventoEs400() {
        assertThrows(BadRequestException.class, () ->
            recurso.registrarEventoConArchivos(
                GUIA,
                List.of(parte("archivos", "rueda.jpg", "foto"))
            )
        );
        verifyNoInteractions(recurso.eventoServicio);
    }

    @Test
    void elMultipartConUnEventoMalFormadoEs400() {
        assertThrows(BadRequestException.class, () ->
            recurso.registrarEventoConArchivos(
                GUIA,
                List.of(parte(GuiaResource.PARTE_EVENTO, null, "{roto"))
            )
        );
    }

    @Test
    @SuppressWarnings({ "unchecked", "rawtypes" })
    void elMultipartValidaElEventoComoUnCuerpoJson() {
        ConstraintViolation<CrearEventoViajeDto> violacion = mock(
            ConstraintViolation.class
        );
        when(
            recurso.validador.validate(any(CrearEventoViajeDto.class))
        ).thenReturn((Set) Set.of(violacion));

        ConstraintViolationException e = assertThrows(
            ConstraintViolationException.class,
            () ->
                recurso.registrarEventoConArchivos(
                    GUIA,
                    List.of(
                        parte(
                            GuiaResource.PARTE_EVENTO,
                            null,
                            "{\"tipo\":\"INCIDENTE\"}"
                        )
                    )
                )
        );
        assertEquals(Set.of(violacion), e.getConstraintViolations());
        verifyNoInteractions(recurso.eventoServicio);
    }
}
