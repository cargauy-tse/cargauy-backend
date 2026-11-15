package uy.carga.tse.logica.evento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.ejb.SessionContext;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.evento.ArchivoEventoDto;
import uy.carga.tse.datatypes.evento.CrearEventoCargaDto;
import uy.carga.tse.datatypes.evento.CrearEventoFinDto;
import uy.carga.tse.datatypes.evento.CrearEventoIncidenteDto;
import uy.carga.tse.datatypes.evento.CrearEventoInicioDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoIncidente;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.mensajeria.ColaMensajes;
import uy.carga.tse.logica.mensajeria.Topicos;
import uy.carga.tse.logica.testsupport.MutableClock;

class EventoViajeServicioTest {

    private static final Instant AHORA = Instant.parse("2026-10-16T15:00:00Z");

    private final EventoViajeServicio servicio = new EventoViajeServicio();
    private final Guia guia = conId(new Guia());
    private final Chofer chofer = conId(new Chofer());

    @BeforeEach
    void preparar() {
        servicio.eventoRepositorio = mock(EventoViajeRepositorio.class);
        servicio.guiaRepositorio = mock(GuiaRepositorio.class);
        servicio.contexto = mock(SessionContext.class);
        servicio.eventoMapper = new EventoViajeMapperImpl();
        servicio.servicioArchivos = mock(ArchivoServicioLocal.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.colaMensajes = mock(ColaMensajes.class);
        servicio.reloj = new MutableClock(AHORA);

        chofer.setUsuario(conId(new Usuario()));
        guia.setChofer(chofer);
        guia.setEmpresa(conId(new Empresa()));
        guia.setEstado(EstadoGuia.PENDIENTE);

        Principal caller = () -> chofer.getUsuario().getId().toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(servicio.guiaRepositorio.conChofer(guia.getId())).thenReturn(
            Optional.of(guia)
        );
        when(servicio.eventoRepositorio.insert(any())).thenAnswer(i ->
            i.getArgument(0)
        );
    }

    private void adjuntaComo(String tipoMime) {
        when(
            servicio.servicioArchivos.adjuntar(
                any(),
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                any()
            )
        ).thenAnswer(i -> {
            Archivo archivo = conId(new Archivo());
            archivo.setNombre(i.<ArchivoSubido>getArgument(2).nombre());
            archivo.setTipoMime(tipoMime);
            return archivo;
        });
        when(servicio.servicioArchivos.url(any())).thenAnswer(
            i -> "url/" + i.<Archivo>getArgument(0).getNombre()
        );
    }

    @Test
    void registraElInicioYPasaLaGuiaAEnCurso() {
        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            inicio(UUID.randomUUID())
        );

        assertTrue(registrado.nuevo());
        assertEquals("INICIO", registrado.evento().tipo());
        assertEquals(guia.getId(), registrado.evento().guiaId());
        assertEquals(EstadoGuia.EN_CURSO, guia.getEstado());
        verify(servicio.guiaRepositorio).update(guia);
        verify(servicio.colaMensajes, never()).encolar(any(), any(), any());
    }

    @Test
    void usaElIdGeneradoPorElDispositivo() {
        UUID id = UUID.randomUUID();

        servicio.registrar(guia.getId(), inicio(id));

        ArgumentCaptor<EventoViaje> insertado = ArgumentCaptor.forClass(
            EventoViaje.class
        );
        verify(servicio.eventoRepositorio).insert(insertado.capture());
        assertEquals(id, insertado.getValue().getId());
        assertEquals(guia, insertado.getValue().getGuia());
    }

    @Test
    void registraUnaCargaSinCambiarElEstado() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        DetalleEventoViajeDto carga = servicio
            .registrar(guia.getId(), carga(AHORA))
            .evento();

        assertEquals("CARGA", carga.tipo());
        assertEquals(new BigDecimal("1200"), carga.peso());
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    @Test
    void rechazaUnSegundoInicio() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        rechaza(ConflictoException.class, CodigoError.VIAJE_YA_INICIADO, () ->
            servicio.registrar(guia.getId(), inicio(UUID.randomUUID()))
        );
    }

    @Test
    void rechazaUnaCargaSinInicio() {
        rechaza(ConflictoException.class, CodigoError.VIAJE_NO_INICIADO, () ->
            servicio.registrar(guia.getId(), carga(AHORA))
        );
    }

    @Test
    void rechazaUnFinSinInicio() {
        rechaza(ConflictoException.class, CodigoError.VIAJE_NO_INICIADO, () ->
            servicio.registrar(guia.getId(), fin())
        );
    }

    @Test
    void rechazaEventosDespuesDeUnFinDelChofer() {
        finalizada(false);

        rechaza(ConflictoException.class, CodigoError.VIAJE_FINALIZADO, () ->
            servicio.registrar(guia.getId(), carga(AHORA.minusSeconds(60)))
        );
    }

    @Test
    void aceptaUnaCargaAtrasadaSiElFinEsAutogenerado() {
        EventoFin autogenerado = finalizada(true);

        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            carga(AHORA.minus(Duration.ofHours(2)))
        );

        assertTrue(registrado.nuevo());
        assertEquals(EstadoGuia.FINALIZADA, guia.getEstado());
        // Se vuelve a auditar con el mismo fin
        verificaQueEncola(autogenerado.getId());
    }

    @Test
    void rechazaUnaCargaPosteriorAlFinAutogenerado() {
        finalizada(true);

        rechaza(ConflictoException.class, CodigoError.VIAJE_FINALIZADO, () ->
            servicio.registrar(guia.getId(), carga(AHORA))
        );
    }

    @Test
    void elFinDelChoferReemplazaAlAutogenerado() {
        EventoFin autogenerado = finalizada(true);
        CrearEventoFinDto dto = fin();

        DetalleEventoViajeDto registrado = servicio
            .registrar(guia.getId(), dto)
            .evento();

        InOrder orden = inOrder(servicio.eventoRepositorio);
        orden.verify(servicio.eventoRepositorio).delete(autogenerado);
        orden.verify(servicio.eventoRepositorio).insert(any(EventoFin.class));
        assertEquals(dto.id(), registrado.id());
        assertFalse(registrado.autogenerado());
        assertEquals(EstadoGuia.FINALIZADA, guia.getEstado());
        verificaQueEncola(dto.id());
    }

    @Test
    void encolaLaAuditoriaDelViajeAlRegistrarElFin() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        CrearEventoFinDto dto = fin();

        servicio.registrar(guia.getId(), dto);

        assertEquals(EstadoGuia.FINALIZADA, guia.getEstado());
        verificaQueEncola(dto.id());
    }

    @Test
    void noEncolaLaAuditoriaPorUnEventoDeUnViajeEnCurso() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        servicio.registrar(guia.getId(), carga(AHORA.minusSeconds(60)));

        verify(servicio.colaMensajes, never()).encolar(any(), any(), any());
    }

    @Test
    void devuelveElEventoExistenteSiSeReenvia() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        UUID id = UUID.randomUUID();
        EventoInicio existente = new EventoInicio();
        existente.setId(id);
        existente.setGuia(guia);
        existente.setTimestamp(AHORA);
        when(servicio.eventoRepositorio.findById(id)).thenReturn(
            Optional.of(existente)
        );

        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            inicio(id)
        );

        assertFalse(registrado.nuevo());
        assertEquals(id, registrado.evento().id());
        verify(servicio.eventoRepositorio, never()).insert(any());
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    @Test
    void rechazaUnIdUsadoEnOtraGuia() {
        UUID id = UUID.randomUUID();
        EventoInicio deOtraGuia = new EventoInicio();
        deOtraGuia.setId(id);
        deOtraGuia.setGuia(conId(new Guia()));
        when(servicio.eventoRepositorio.findById(id)).thenReturn(
            Optional.of(deOtraGuia)
        );

        rechaza(ConflictoException.class, CodigoError.ID_EVENTO_EN_USO, () ->
            servicio.registrar(guia.getId(), inicio(id))
        );
    }

    @Test
    void respondeNoEncontradaSiNoEsElChoferAsignado() {
        Chofer otro = conId(new Chofer());
        otro.setUsuario(conId(new Usuario()));
        guia.setChofer(otro);

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.registrar(guia.getId(), inicio(UUID.randomUUID()))
        );
    }

    @Test
    void respondeNoEncontradaSiLaGuiaNoTieneChofer() {
        guia.setChofer(null);

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.registrar(guia.getId(), inicio(UUID.randomUUID()))
        );
    }

    @Test
    void rechazaTimestampsFuturos() {
        Instant futuro = AHORA.plus(
            EventoViajeServicio.TOLERANCIA_RELOJ
        ).plusSeconds(1);

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.FECHA_EVENTO_FUTURA,
            () ->
                servicio.registrar(
                    guia.getId(),
                    new CrearEventoInicioDto(UUID.randomUUID(), futuro, null)
                )
        );
    }

    @Test
    void guardaYDevuelveLaUbicacionDelDispositivo() {
        CoordenadaDto ubicacion = new CoordenadaDto(-34.9058, -56.1913);

        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            new CrearEventoInicioDto(
                UUID.randomUUID(),
                AHORA.minusSeconds(60),
                ubicacion
            )
        );

        ArgumentCaptor<EventoViaje> insertado = ArgumentCaptor.forClass(
            EventoViaje.class
        );
        verify(servicio.eventoRepositorio).insert(insertado.capture());
        // JTS: x = longitud, y = latitud
        assertEquals(-56.1913, insertado.getValue().getUbicacion().getX());
        assertEquals(-34.9058, insertado.getValue().getUbicacion().getY());
        assertEquals(ubicacion, registrado.evento().ubicacion());
    }

    @Test
    void registraSinUbicacionSiElDispositivoNoLaTiene() {
        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            inicio(UUID.randomUUID())
        );

        assertNull(registrado.evento().ubicacion());
    }

    @Test
    void aceptaUnRelojAdelantadoDentroDeLaTolerancia() {
        Instant adelantado = AHORA.plus(EventoViajeServicio.TOLERANCIA_RELOJ);

        assertTrue(
            servicio
                .registrar(
                    guia.getId(),
                    new CrearEventoInicioDto(
                        UUID.randomUUID(),
                        adelantado,
                        null
                    )
                )
                .nuevo()
        );
    }

    @Test
    void adjuntaLasFotosAlIncidente() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        adjuntaComo("image/jpeg");

        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            incidente(UUID.randomUUID()),
            List.of(foto("a.jpg"), foto("b.jpg"))
        );

        assertTrue(registrado.nuevo());
        assertEquals(
            List.of(
                new ArchivoEventoDto("a.jpg", "url/a.jpg"),
                new ArchivoEventoDto("b.jpg", "url/b.jpg")
            ),
            registrado.evento().archivos()
        );
        InOrder orden = inOrder(
            servicio.eventoRepositorio,
            servicio.servicioArchivos
        );
        orden.verify(servicio.eventoRepositorio).insert(any());
        orden
            .verify(servicio.servicioArchivos, times(2))
            .adjuntar(any(), eq(EventoIncidente.ADJUNTO_ARCHIVOS), any());
    }

    @Test
    void unIncidenteSinFotosTieneLaListaVaciaYLosDemasNull() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        DetalleEventoViajeDto incidente = servicio
            .registrar(guia.getId(), incidente(UUID.randomUUID()))
            .evento();
        DetalleEventoViajeDto carga = servicio
            .registrar(guia.getId(), carga(AHORA.minusSeconds(30)))
            .evento();

        assertEquals(List.of(), incidente.archivos());
        assertNull(carga.archivos());
        verify(servicio.servicioArchivos, never()).adjuntar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void rechazaArchivosQueNoSonImagenes() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        adjuntaComo("application/pdf");

        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.registrar(
                    guia.getId(),
                    incidente(UUID.randomUUID()),
                    List.of(foto("doc.pdf"))
                )
        );

        // El rollback deshace el evento y borra el archivo guardado
        assertEquals(CodigoError.ARCHIVO_NO_IMAGEN, e.codigo());
    }

    @Test
    void rechazaMasArchivosQueElMaximo() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        List<ArchivoSubido> fotos = Collections.nCopies(
            EventoViajeServicio.MAXIMO_ARCHIVOS + 1,
            foto("a.jpg")
        );

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.DEMASIADOS_ARCHIVOS,
            () ->
                servicio.registrar(
                    guia.getId(),
                    incidente(UUID.randomUUID()),
                    fotos
                )
        );
        verify(servicio.servicioArchivos, never()).adjuntar(
            any(),
            any(),
            any()
        );
    }

    @Test
    void rechazaArchivosEnEventosQueNoSonIncidentes() {
        guia.setEstado(EstadoGuia.EN_CURSO);

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.ARCHIVOS_NO_PERMITIDOS,
            () ->
                servicio.registrar(
                    guia.getId(),
                    carga(AHORA.minusSeconds(30)),
                    List.of(foto("a.jpg"))
                )
        );
    }

    @Test
    void elReenvioDeUnIncidenteIgnoraLosArchivos() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        UUID id = UUID.randomUUID();
        EventoIncidente existente = new EventoIncidente();
        existente.setId(id);
        existente.setGuia(guia);
        existente.setTimestamp(AHORA);
        existente.setDescripcion("Pinchadura");
        when(servicio.eventoRepositorio.findById(id)).thenReturn(
            Optional.of(existente)
        );
        Archivo guardado = conId(new Archivo());
        guardado.setNombre("a.jpg");
        when(
            servicio.servicioArchivos.adjuntos(
                EventoIncidente.ADJUNTO_ARCHIVOS,
                existente
            )
        ).thenReturn(
            Adjuntos.vacio().conTodos(
                existente,
                EventoIncidente.ADJUNTO_ARCHIVOS,
                List.of(guardado),
                a -> "url/" + a.getNombre()
            )
        );

        EventoRegistrado registrado = servicio.registrar(
            guia.getId(),
            incidente(id),
            List.of(foto("a.jpg"))
        );

        assertFalse(registrado.nuevo());
        assertEquals(
            List.of(new ArchivoEventoDto("a.jpg", "url/a.jpg")),
            registrado.evento().archivos()
        );
        verify(servicio.servicioArchivos, never()).adjuntar(
            any(),
            any(),
            any()
        );
        verify(servicio.eventoRepositorio, never()).insert(any());
    }

    @Test
    void finalizaPorVencimientoUnViajeEnCurso() {
        guia.setEstado(EstadoGuia.EN_CURSO);
        when(servicio.guiaRepositorio.findById(guia.getId())).thenReturn(
            Optional.of(guia)
        );
        // El id del fin lo asigna Hibernate al insertarlo
        EventoFin conIdAsignado = conId(new EventoFin());
        when(
            servicio.eventoRepositorio.insert(any(EventoFin.class))
        ).thenReturn(conIdAsignado);

        servicio.finalizarPorVencimiento(guia.getId());

        ArgumentCaptor<EventoViaje> insertado = ArgumentCaptor.forClass(
            EventoViaje.class
        );
        verify(servicio.eventoRepositorio).insert(insertado.capture());
        EventoFin fin = (EventoFin) insertado.getValue();
        assertTrue(fin.getAutogenerado());
        assertEquals(AHORA, fin.getTimestamp());
        assertEquals(null, fin.getId());
        assertEquals(EstadoGuia.FINALIZADA, guia.getEstado());
        verify(servicio.guiaRepositorio).update(guia);
        verificaQueEncola(conIdAsignado.getId());
    }

    @Test
    void noFinalizaPorVencimientoUnViajeYaFinalizado() {
        guia.setEstado(EstadoGuia.FINALIZADA);
        when(servicio.guiaRepositorio.findById(guia.getId())).thenReturn(
            Optional.of(guia)
        );

        servicio.finalizarPorVencimiento(guia.getId());

        verify(servicio.eventoRepositorio, never()).insert(any());
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    @Test
    void listaLosEventosDeLaGuiaAlChoferAsignado() {
        EventoInicio inicio = evento(new EventoInicio());
        EventoCarga carga = evento(new EventoCarga());
        carga.setPeso(new BigDecimal("1200"));
        when(servicio.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(inicio, carga)
        );
        when(
            servicio.servicioArchivos.adjuntos(
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());

        List<DetalleEventoViajeDto> eventos = servicio.listar(guia.getId());

        assertEquals(
            List.of(inicio.getId(), carga.getId()),
            eventos.stream().map(DetalleEventoViajeDto::id).toList()
        );
        assertEquals("INICIO", eventos.get(0).tipo());
        assertEquals("CARGA", eventos.get(1).tipo());
        assertEquals(new BigDecimal("1200"), eventos.get(1).peso());
        assertNull(eventos.get(1).archivos());
    }

    @Test
    void listaLosEventosAlEncargadoDeLaEmpresa() {
        guia.setChofer(null);
        when(
            servicio.accesoEmpresa.esEncargadoDe(guia.getEmpresa().getId())
        ).thenReturn(true);
        when(servicio.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(evento(new EventoInicio()))
        );
        when(
            servicio.servicioArchivos.adjuntos(
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());

        assertEquals(1, servicio.listar(guia.getId()).size());
    }

    @Test
    void listaLosEventosAlFuncionario() {
        guia.setChofer(null);
        when(servicio.contexto.isCallerInRole(Roles.FUNCIONARIO)).thenReturn(
            true
        );
        when(servicio.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(evento(new EventoInicio()))
        );
        when(
            servicio.servicioArchivos.adjuntos(
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());

        assertEquals(1, servicio.listar(guia.getId()).size());
    }

    @Test
    void listaLosEventosALaAutoridad() {
        guia.setChofer(null);
        when(servicio.contexto.isCallerInRole(Roles.AUTORIDAD)).thenReturn(
            true
        );
        when(servicio.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(evento(new EventoInicio()))
        );
        when(
            servicio.servicioArchivos.adjuntos(
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());

        assertEquals(1, servicio.listar(guia.getId()).size());
    }

    @Test
    void respondeNoEncontradaAlListarSiNoTieneAcceso() {
        Chofer otro = conId(new Chofer());
        otro.setUsuario(conId(new Usuario()));
        guia.setChofer(otro);

        ExcepcionNegocio e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.listar(guia.getId())
        );
        assertEquals(CodigoError.GUIA_NO_ENCONTRADA, e.codigo());
        verify(servicio.eventoRepositorio, never()).deGuia(any());
    }

    @Test
    void incluyeLasFotosDeLosIncidentes() {
        EventoInicio inicio = evento(new EventoInicio());
        EventoIncidente incidente = evento(new EventoIncidente());
        incidente.setDescripcion("Pinchadura");
        when(servicio.eventoRepositorio.deGuia(guia.getId())).thenReturn(
            List.of(inicio, incidente)
        );
        Archivo foto = conId(new Archivo());
        foto.setNombre("a.jpg");
        ArgumentCaptor<EntidadBase[]> consultados = ArgumentCaptor.forClass(
            EntidadBase[].class
        );
        when(
            servicio.servicioArchivos.adjuntos(
                eq(EventoIncidente.ADJUNTO_ARCHIVOS),
                consultados.capture()
            )
        ).thenReturn(
            Adjuntos.vacio().conTodos(
                incidente,
                EventoIncidente.ADJUNTO_ARCHIVOS,
                List.of(foto),
                a -> "url/" + a.getNombre()
            )
        );

        List<DetalleEventoViajeDto> eventos = servicio.listar(guia.getId());

        assertEquals(
            List.of(new ArchivoEventoDto("a.jpg", "url/a.jpg")),
            eventos.get(1).archivos()
        );
        assertEquals("Pinchadura", eventos.get(1).descripcion());
        assertNull(eventos.get(0).archivos());
        // Solo se consultan los archivos de los incidentes
        assertEquals(List.of(incidente), List.of(consultados.getValue()));
    }

    /** Un evento de la guia con id y timestamp. */
    private <T extends EventoViaje> T evento(T evento) {
        conId(evento);
        evento.setGuia(guia);
        evento.setTimestamp(AHORA.minusSeconds(60));
        return evento;
    }

    private void verificaQueEncola(UUID finId) {
        verify(servicio.colaMensajes).encolar(
            Topicos.VIAJE_FINALIZADO,
            guia.getId().toString(),
            "{\"guiaId\":\"" + guia.getId() + "\",\"finId\":\"" + finId + "\"}"
        );
    }

    /** La guia queda FINALIZADA con un fin registrado una hora antes. */
    private EventoFin finalizada(boolean autogenerado) {
        guia.setEstado(EstadoGuia.FINALIZADA);
        EventoFin fin = conId(new EventoFin());
        fin.setGuia(guia);
        fin.setTimestamp(AHORA.minus(Duration.ofHours(1)));
        fin.setAutogenerado(autogenerado);
        when(servicio.eventoRepositorio.fin(guia.getId())).thenReturn(
            Optional.of(fin)
        );
        return fin;
    }

    private void rechaza(
        Class<? extends ExcepcionNegocio> tipo,
        CodigoError codigo,
        Executable accion
    ) {
        ExcepcionNegocio e = assertThrows(tipo, accion);
        assertEquals(codigo, e.codigo());
        verify(servicio.eventoRepositorio, never()).insert(any());
        verify(servicio.eventoRepositorio, never()).delete(any());
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    private static CrearEventoInicioDto inicio(UUID id) {
        return new CrearEventoInicioDto(id, AHORA.minusSeconds(60), null);
    }

    private static CrearEventoCargaDto carga(Instant timestamp) {
        return new CrearEventoCargaDto(
            UUID.randomUUID(),
            timestamp,
            new BigDecimal("1200"),
            null
        );
    }

    private static CrearEventoIncidenteDto incidente(UUID id) {
        return new CrearEventoIncidenteDto(
            id,
            AHORA.minusSeconds(60),
            "Pinchadura",
            null
        );
    }

    private static ArchivoSubido foto(String nombre) {
        return new ArchivoSubido(nombre, new ByteArrayInputStream(new byte[0]));
    }

    private static CrearEventoFinDto fin() {
        return new CrearEventoFinDto(
            UUID.randomUUID(),
            AHORA.minusSeconds(60),
            null
        );
    }
}
