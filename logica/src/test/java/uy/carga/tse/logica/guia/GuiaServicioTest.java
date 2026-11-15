package uy.carga.tse.logica.guia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.chofer.ChoferDisponibleDto;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.RecorridoGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaFuncionarioDto;
import uy.carga.tse.datatypes.guia.RutaGuiaDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.RutaGuia;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.comun.Coordenadas;
import uy.carga.tse.logica.comun.Polilineas;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;
import uy.carga.tse.logica.viaje.ConsultaRecorrido;

class GuiaServicioTest {

    private static final UUID USUARIO_ID = UUID.randomUUID();
    // 12:00 en Montevideo (UTC-3)
    private static final Instant AHORA = Instant.parse("2026-10-12T15:00:00Z");
    private static final LocalDate HOY = LocalDate.of(2026, 10, 12);
    private static final CoordenadaDto MONTEVIDEO = new CoordenadaDto(
        -34.9058,
        -56.1913
    );
    private static final CoordenadaDto SALTO = new CoordenadaDto(
        -31.3833,
        -57.9667
    );
    private static final CoordenadaDto PAYSANDU = new CoordenadaDto(
        -32.3214,
        -58.0756
    );

    private final GuiaServicio servicio = new GuiaServicio();
    private final MutableClock reloj = new MutableClock(AHORA);
    private final Empresa empresa = conId(new Empresa());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final Chofer chofer = conId(new Chofer());
    private final Guia guia = conId(new Guia());
    private final InspeccionTecnicaVehicular itv = conId(
        new InspeccionTecnicaVehicular()
    );
    private final PermisoNacionalDeCirculacion pnc = conId(
        new PermisoNacionalDeCirculacion()
    );

    @BeforeEach
    void preparar() {
        servicio.guiaRepositorio = mock(GuiaRepositorio.class);
        servicio.rutaGuiaRepositorio = mock(RutaGuiaRepositorio.class);
        servicio.consultaRecorrido = mock(ConsultaRecorrido.class);
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        servicio.choferRepositorio = mock(ChoferRepositorio.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.contexto = mock(SessionContext.class);
        servicio.reloj = reloj;
        servicio.guiaMapper = new GuiaMapperImpl();

        vehiculo.setEmpresa(empresa);
        vehiculo.setCapacidad(new BigDecimal("20000"));
        itv.setFechaVencimiento(HOY.plusYears(1));
        pnc.setFechaVencimiento(HOY.plusYears(1));
        chofer.setUsuario(conId(new Usuario()));
        vehiculo.setInspeccionTecnicaVehicular(itv);
        vehiculo.setPermisoNacionalDeCirculacion(pnc);

        Principal caller = () -> USUARIO_ID.toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(
            servicio.contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA)
        ).thenReturn(true);
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            true
        );
        when(servicio.empresaRepositorio.findById(empresa.getId())).thenReturn(
            Optional.of(empresa)
        );
        when(
            servicio.vehiculoRepositorio.findById(vehiculo.getId())
        ).thenReturn(Optional.of(vehiculo));
        when(
            servicio.choferRepositorio.deEmpresa(
                chofer.getUsuario().getId(),
                empresa.getId()
            )
        ).thenReturn(Optional.of(chofer));
        when(servicio.guiaRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.guiaRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
        when(servicio.guiaRepositorio.conChofer(guia.getId())).thenReturn(
            Optional.of(guia)
        );

        guia.setEmpresa(empresa);
        guia.setRubroCliente(Rubro.ALIMENTOS);
        guia.setTipoCarga(TipoCarga.GENERAL);
        guia.setPesoCarga(new BigDecimal("15000"));
        guia.setFecha(HOY.plusDays(1));
        guia.setOrigen("Montevideo");
        guia.setDestino("Salto");
        guia.setUbicacionOrigen(Coordenadas.aPunto(MONTEVIDEO));
        guia.setUbicacionDestino(Coordenadas.aPunto(SALTO));
        guia.setEstado(EstadoGuia.INCOMPLETA);
    }

    @Test
    void creaLaGuiaIncompletaSinVehiculoNiChofer() {
        DetalleGuiaDto detalle = servicio.crearGuia(datos(null, null));

        assertEquals("INCOMPLETA", detalle.estado());
        assertEquals(empresa.getId(), detalle.empresaId());
        assertEquals("ALIMENTOS", detalle.rubroCliente());
        assertEquals("GENERAL", detalle.tipoCarga());
        assertEquals("Montevideo", detalle.origen());
        assertEquals(MONTEVIDEO, detalle.ubicacionOrigen());
        assertEquals(SALTO, detalle.ubicacionDestino());
        assertNull(detalle.vehiculoId());
        assertNull(detalle.choferId());
        verifyNoInteractions(
            servicio.vehiculoRepositorio,
            servicio.choferRepositorio
        );
    }

    @Test
    void creaLaGuiaPendienteConVehiculoYChofer() {
        DetalleGuiaDto detalle = servicio.crearGuia(
            datos(vehiculo.getId(), chofer.getUsuario().getId())
        );

        assertEquals("PENDIENTE", detalle.estado());
        assertEquals(vehiculo.getId(), detalle.vehiculoId());
        assertEquals(chofer.getUsuario().getId(), detalle.choferId());
    }

    @Test
    void creaLaGuiaIncompletaConSoloVehiculo() {
        DetalleGuiaDto detalle = servicio.crearGuia(
            datos(vehiculo.getId(), null)
        );

        assertEquals("INCOMPLETA", detalle.estado());
        assertEquals(vehiculo.getId(), detalle.vehiculoId());
    }

    @Test
    void noCreaGuiasEnUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(Instant.parse("2026-10-01T12:00:00Z"));

        rechaza(
            ConflictoException.class,
            CodigoError.EMPRESA_DADA_DE_BAJA,
            () -> servicio.crearGuia(datos(null, null))
        );
        verify(servicio.guiaRepositorio, never()).insert(any());
    }

    @Test
    void noEncuentraLaEmpresaSiNoEsEncargado() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.EMPRESA_NO_ENCONTRADA,
            () -> servicio.crearGuia(datos(null, null))
        );
    }

    @Test
    void rechazaFechaAnteriorAHoy() {
        rechaza(
            ValidacionNegocioException.class,
            CodigoError.FECHA_PASADA,
            () -> servicio.crearGuia(conFecha(HOY.minusDays(1)))
        );
    }

    @Test
    void aceptaFechaDeHoyEnMontevideo() {
        // 22:00 del 12 en Montevideo, ya 13 en UTC
        reloj.set(Instant.parse("2026-10-13T01:00:00Z"));

        DetalleGuiaDto detalle = servicio.crearGuia(conFecha(HOY));

        assertEquals(HOY, detalle.fecha());
    }

    @Test
    void guardaLaRutaAlCrear() {
        DetalleGuiaDto detalle = servicio.crearGuia(datos(null, null));

        ArgumentCaptor<RutaGuia> ruta = ArgumentCaptor.forClass(RutaGuia.class);
        verify(servicio.rutaGuiaRepositorio).save(ruta.capture());
        assertEquals(detalle.id(), ruta.getValue().getGuiaId());
        assertEquals(3, ruta.getValue().getTrazado().getNumPoints());
        assertEquals(
            new BigDecimal("512.347"),
            ruta.getValue().getDistanciaKm()
        );
        assertEquals(22140, ruta.getValue().getDuracionSegundos());
        assertEquals(AHORA, ruta.getValue().getCalculada());
    }

    @Test
    void reemplazaLaRutaAlModificar() {
        servicio.modificarGuia(guia.getId(), modificacionValida());

        ArgumentCaptor<RutaGuia> ruta = ArgumentCaptor.forClass(RutaGuia.class);
        verify(servicio.rutaGuiaRepositorio).save(ruta.capture());
        assertEquals(guia.getId(), ruta.getValue().getGuiaId());
    }

    @Test
    void aceptaRutaQueEmpiezaYTerminaCercaDeOrigenYDestino() {
        // ~300 m de corrimiento en cada extremo (ajuste a la calle)
        CoordenadaDto cercaOrigen = new CoordenadaDto(-34.9085, -56.1913);
        CoordenadaDto cercaDestino = new CoordenadaDto(-31.3806, -57.9667);

        servicio.crearGuia(conRuta(ruta(cercaOrigen, cercaDestino)));

        verify(servicio.rutaGuiaRepositorio).save(any());
    }

    @Test
    void rechazaRutaQueNoEmpiezaEnElOrigen() {
        rechazaRuta(ruta(PAYSANDU, SALTO));
    }

    @Test
    void rechazaRutaQueNoTerminaEnElDestino() {
        rechazaRuta(ruta(MONTEVIDEO, PAYSANDU));
    }

    @Test
    void rechazaRutaMalFormada() {
        rechazaRuta(new RutaGuiaDto("no es una polilinea", BigDecimal.ONE, 1));
    }

    @Test
    void rechazaRutaDeUnSoloPunto() {
        rechazaRuta(new RutaGuiaDto("_p~iF~ps|U", BigDecimal.ONE, 1));
    }

    @Test
    void rechazaModificarConRutaInvalida() {
        ModificarGuiaDto valida = modificacionValida();
        ModificarGuiaDto dto = new ModificarGuiaDto(
            valida.rubroCliente(),
            valida.tipoCarga(),
            valida.pesoCarga(),
            valida.fecha(),
            valida.origen(),
            valida.destino(),
            valida.ubicacionOrigen(),
            valida.ubicacionDestino(),
            ruta(SALTO, PAYSANDU),
            null,
            null
        );

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.RUTA_INVALIDA,
            () -> servicio.modificarGuia(guia.getId(), dto)
        );
        verify(servicio.rutaGuiaRepositorio, never()).save(any());
    }

    @Test
    void devuelveLaRutaGuardada() {
        RutaGuiaDto esperada = ruta(MONTEVIDEO, SALTO);
        RutaGuia ruta = new RutaGuia();
        ruta.setGuiaId(guia.getId());
        ruta.setTrazado(Polilineas.decodificar(esperada.polilinea()));
        ruta.setDistanciaKm(esperada.distanciaKm());
        ruta.setDuracionSegundos(esperada.duracionSegundos());
        when(servicio.rutaGuiaRepositorio.findById(guia.getId())).thenReturn(
            Optional.of(ruta)
        );

        assertEquals(esperada, servicio.obtenerRuta(guia.getId()));
    }

    @Test
    void noEncuentraLaRutaDeUnaGuiaSinRuta() {
        when(servicio.rutaGuiaRepositorio.findById(guia.getId())).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerRuta(guia.getId())
        );
        assertEquals(CodigoError.RUTA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void devuelveElRecorridoDeLaGuia() {
        RecorridoGuiaDto recorrido = new RecorridoGuiaDto(
            BigDecimal.ONE,
            AHORA,
            AHORA,
            false,
            List.of()
        );
        when(servicio.consultaRecorrido.de(guia.getId())).thenReturn(
            Optional.of(recorrido)
        );

        assertEquals(recorrido, servicio.obtenerRecorrido(guia.getId()));
    }

    @Test
    void noEncuentraElRecorridoDeUnViajeSinPosiciones() {
        when(servicio.consultaRecorrido.de(guia.getId())).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerRecorrido(guia.getId())
        );
        assertEquals(CodigoError.RECORRIDO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void noEncuentraElRecorridoDeUnaGuiaQueNoPuedeVer() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerRecorrido(guia.getId())
        );
        assertEquals(CodigoError.GUIA_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(servicio.consultaRecorrido);
    }

    @Test
    void noEncuentraLaRutaDeUnaGuiaQueNoPuedeVer() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtenerRuta(guia.getId())
        );
        assertEquals(CodigoError.GUIA_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(servicio.rutaGuiaRepositorio);
    }

    @Test
    void rechazaOrigenIgualADestino() {
        CrearGuiaDto dto = new CrearGuiaDto(
            empresa.getId(),
            "alimentos",
            "general",
            new BigDecimal("15000"),
            HOY,
            "Montevideo",
            "Montevideo",
            MONTEVIDEO,
            new CoordenadaDto(-34.9058, -56.1913),
            ruta(MONTEVIDEO, new CoordenadaDto(-34.9058, -56.1913)),
            null,
            null
        );

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.ORIGEN_IGUAL_DESTINO,
            () -> servicio.crearGuia(dto)
        );
    }

    @Test
    void noEncuentraElVehiculoDeOtraEmpresa() {
        vehiculo.setEmpresa(conId(new Empresa()));

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.VEHICULO_NO_ENCONTRADO,
            () -> servicio.crearGuia(datos(vehiculo.getId(), null))
        );
    }

    @Test
    void noEncuentraElVehiculoInexistente() {
        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.VEHICULO_NO_ENCONTRADO,
            () -> servicio.crearGuia(datos(UUID.randomUUID(), null))
        );
    }

    @Test
    void rechazaPesoMayorALaCapacidad() {
        vehiculo.setCapacidad(new BigDecimal("14999.999"));

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.CAPACIDAD_EXCEDIDA,
            () -> servicio.crearGuia(datos(vehiculo.getId(), null))
        );
    }

    @Test
    void aceptaPesoIgualALaCapacidad() {
        vehiculo.setCapacidad(new BigDecimal("15000.000"));

        DetalleGuiaDto detalle = servicio.crearGuia(
            datos(vehiculo.getId(), null)
        );

        assertEquals(vehiculo.getId(), detalle.vehiculoId());
    }

    @Test
    void rechazaSinItv() {
        vehiculo.setInspeccionTecnicaVehicular(null);

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.ITV_NO_VIGENTE,
            () -> servicio.crearGuia(datos(vehiculo.getId(), null))
        );
    }

    @Test
    void rechazaItvVencidaParaLaFecha() {
        itv.setFechaVencimiento(HOY.plusDays(4));

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.ITV_NO_VIGENTE,
            () -> servicio.crearGuia(conVehiculoYFecha(HOY.plusDays(5)))
        );
    }

    @Test
    void aceptaItvQueVenceElDiaDeLaGuia() {
        itv.setFechaVencimiento(HOY.plusDays(5));

        DetalleGuiaDto detalle = servicio.crearGuia(
            conVehiculoYFecha(HOY.plusDays(5))
        );

        assertEquals(vehiculo.getId(), detalle.vehiculoId());
    }

    @Test
    void rechazaSinPnc() {
        vehiculo.setPermisoNacionalDeCirculacion(null);

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.PNC_NO_VIGENTE,
            () -> servicio.crearGuia(datos(vehiculo.getId(), null))
        );
    }

    @Test
    void rechazaPncVencidaParaLaFecha() {
        pnc.setFechaVencimiento(HOY.plusDays(4));

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.PNC_NO_VIGENTE,
            () -> servicio.crearGuia(conVehiculoYFecha(HOY.plusDays(5)))
        );
    }

    @Test
    void noEncuentraElChoferDeOtraEmpresa() {
        // deEmpresa no devuelve nada para un chofer que no es de la empresa
        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.CHOFER_NO_ENCONTRADO,
            () -> servicio.crearGuia(datos(null, UUID.randomUUID()))
        );
    }

    @Test
    void rechazaTipoCargaInvalido() {
        CrearGuiaDto dto = new CrearGuiaDto(
            empresa.getId(),
            "alimentos",
            "liquida",
            new BigDecimal("15000"),
            HOY,
            "Montevideo",
            "Salto",
            MONTEVIDEO,
            SALTO,
            ruta(MONTEVIDEO, SALTO),
            null,
            null
        );

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.TIPO_CARGA_INVALIDO,
            () -> servicio.crearGuia(dto)
        );
    }

    // Modificacion

    @Test
    void modificaLaGuiaYRecalculaElEstado() {
        DetalleGuiaDto detalle = servicio.modificarGuia(
            guia.getId(),
            modificacion(
                HOY.plusDays(2),
                vehiculo.getId(),
                chofer.getUsuario().getId()
            )
        );

        assertEquals("PENDIENTE", detalle.estado());
        assertEquals(HOY.plusDays(2), detalle.fecha());
        assertEquals("Paysandu", detalle.destino());
        assertEquals(PAYSANDU, detalle.ubicacionDestino());
        assertEquals(vehiculo.getId(), detalle.vehiculoId());
        assertEquals(chofer.getUsuario().getId(), detalle.choferId());
        assertEquals(empresa.getId(), detalle.empresaId());
        verify(servicio.guiaRepositorio).update(guia);
    }

    @Test
    void quitarElChoferDejaLaGuiaIncompleta() {
        guia.setVehiculo(vehiculo);
        guia.setChofer(chofer);
        guia.setEstado(EstadoGuia.PENDIENTE);

        DetalleGuiaDto detalle = servicio.modificarGuia(
            guia.getId(),
            modificacion(HOY.plusDays(1), vehiculo.getId(), null)
        );

        assertEquals("INCOMPLETA", detalle.estado());
        assertNull(detalle.choferId());
        assertEquals(vehiculo.getId(), detalle.vehiculoId());
    }

    @Test
    void permiteModificarLaGuiaDeUnDiaFuturo() {
        guia.setFecha(HOY.plusDays(1));

        DetalleGuiaDto detalle = servicio.modificarGuia(
            guia.getId(),
            modificacion(HOY.plusDays(2), null, null)
        );

        assertEquals(HOY.plusDays(2), detalle.fecha());
    }

    @Test
    void noModificaGuiasDeUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(Instant.parse("2026-10-01T12:00:00Z"));

        rechaza(
            ConflictoException.class,
            CodigoError.EMPRESA_DADA_DE_BAJA,
            () -> servicio.modificarGuia(guia.getId(), modificacionValida())
        );
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    @Test
    void noEncuentraLaGuiaSiNoEsEncargadoDeSuEmpresa() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.modificarGuia(guia.getId(), modificacionValida())
        );
    }

    @Test
    void noEncuentraLaGuiaInexistente() {
        UUID id = UUID.randomUUID();
        when(servicio.guiaRepositorio.conChofer(id)).thenReturn(
            Optional.empty()
        );

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.modificarGuia(id, modificacionValida())
        );
    }

    @Test
    void rechazaModificarLaGuiaCuyaFechaYaPaso() {
        guia.setFecha(HOY.minusDays(1));

        rechaza(ConflictoException.class, CodigoError.GUIA_NO_MODIFICABLE, () ->
            servicio.modificarGuia(guia.getId(), modificacionValida())
        );
    }

    @Test
    void rechazaModificarLaGuiaCuyaFechaEsHoy() {
        guia.setFecha(HOY);

        rechaza(ConflictoException.class, CodigoError.GUIA_NO_MODIFICABLE, () ->
            servicio.modificarGuia(guia.getId(), modificacionValida())
        );
    }

    @Test
    void rechazaModificarLaGuiaEnCurso() {
        guia.setFecha(HOY);
        guia.setEstado(EstadoGuia.EN_CURSO);

        rechaza(ConflictoException.class, CodigoError.GUIA_NO_MODIFICABLE, () ->
            servicio.modificarGuia(guia.getId(), modificacionValida())
        );
    }

    @Test
    void rechazaModificarLaGuiaFinalizada() {
        guia.setEstado(EstadoGuia.FINALIZADA);

        rechaza(ConflictoException.class, CodigoError.GUIA_NO_MODIFICABLE, () ->
            servicio.modificarGuia(guia.getId(), modificacionValida())
        );
    }

    @Test
    void rechazaModificarConFechaPasada() {
        rechaza(
            ValidacionNegocioException.class,
            CodigoError.FECHA_PASADA,
            () ->
                servicio.modificarGuia(
                    guia.getId(),
                    modificacion(HOY.minusDays(1), null, null)
                )
        );
    }

    @Test
    void revalidaLaItvDelVehiculoParaLaNuevaFecha() {
        guia.setVehiculo(vehiculo);
        itv.setFechaVencimiento(HOY.plusDays(5));

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.ITV_NO_VIGENTE,
            () ->
                servicio.modificarGuia(
                    guia.getId(),
                    modificacion(HOY.plusDays(6), vehiculo.getId(), null)
                )
        );
    }

    @Test
    void rechazaModificarConPesoMayorALaCapacidad() {
        ModificarGuiaDto dto = new ModificarGuiaDto(
            "alimentos",
            "general",
            new BigDecimal("20000.001"),
            HOY.plusDays(1),
            "Montevideo",
            "Salto",
            MONTEVIDEO,
            SALTO,
            ruta(MONTEVIDEO, SALTO),
            vehiculo.getId(),
            null
        );

        rechaza(
            ValidacionNegocioException.class,
            CodigoError.CAPACIDAD_EXCEDIDA,
            () -> servicio.modificarGuia(guia.getId(), dto)
        );
    }

    @Test
    void noEncuentraElChoferDeOtraEmpresaAlModificar() {
        UUID ajeno = UUID.randomUUID();
        when(
            servicio.choferRepositorio.deEmpresa(ajeno, empresa.getId())
        ).thenReturn(Optional.empty());

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.CHOFER_NO_ENCONTRADO,
            () ->
                servicio.modificarGuia(
                    guia.getId(),
                    modificacion(HOY.plusDays(1), null, ajeno)
                )
        );
    }

    // Consulta

    @Test
    void elFuncionarioVeCualquierGuia() {
        comoRol(Roles.FUNCIONARIO);

        assertEquals(guia.getId(), servicio.obtener(guia.getId()).id());
    }

    @Test
    void laAutoridadVeCualquierGuia() {
        comoRol(Roles.AUTORIDAD);

        assertEquals(guia.getId(), servicio.obtener(guia.getId()).id());
    }

    @Test
    void elEncargadoVeLaGuiaDeSuEmpresa() {
        assertEquals(guia.getId(), servicio.obtener(guia.getId()).id());
    }

    @Test
    void elEncargadoNoVeLaGuiaDeOtraEmpresa() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.obtener(guia.getId())
        );
    }

    @Test
    void elChoferVeLaGuiaQueTieneAsignada() {
        comoRol(Roles.CHOFER);
        Chofer propio = conId(new Chofer());
        Usuario usuario = conId(new Usuario());
        propio.setUsuario(usuario);
        when(servicio.contexto.getCallerPrincipal()).thenReturn(() ->
            usuario.getId().toString()
        );
        guia.setChofer(propio);

        assertEquals(
            usuario.getId(),
            servicio.obtener(guia.getId()).choferId()
        );
    }

    @Test
    void elChoferNoVeLaGuiaAsignadaAOtro() {
        comoRol(Roles.CHOFER);
        guia.setChofer(chofer);

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.obtener(guia.getId())
        );
    }

    @Test
    void elChoferNoVeLaGuiaSinChofer() {
        comoRol(Roles.CHOFER);

        rechaza(
            RecursoNoEncontradoException.class,
            CodigoError.GUIA_NO_ENCONTRADA,
            () -> servicio.obtener(guia.getId())
        );
    }

    // Listado por empresa

    @Test
    void elFuncionarioListaLasGuiasDeCualquierEmpresa() {
        comoRol(Roles.FUNCIONARIO);
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(guia.getId(), resultado.content().getFirst().id());
    }

    @Test
    void laAutoridadListaLasGuiasDeCualquierEmpresa() {
        comoRol(Roles.AUTORIDAD);
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(guia.getId(), resultado.content().getFirst().id());
        verify(servicio.accesoEmpresa, never()).esEncargadoDe(any());
    }

    @Test
    void elFuncionarioNoEncuentraLaEmpresaInexistente() {
        comoRol(Roles.FUNCIONARIO);
        UUID id = UUID.randomUUID();
        when(servicio.empresaRepositorio.findById(id)).thenReturn(
            Optional.empty()
        );

        ExcepcionNegocio e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.listarPorEmpresa(
                    id,
                    null,
                    null,
                    null,
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void elEncargadoListaTodasLasGuiasDeSuEmpresa() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
        assertEquals("INCOMPLETA", resultado.content().getFirst().estado());
    }

    @Test
    void elEncargadoNoEncuentraLaEmpresaAjena() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        ExcepcionNegocio e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.listarPorEmpresa(
                    empresa.getId(),
                    null,
                    null,
                    null,
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void elChoferListaSoloSusGuiasDeLaEmpresa() {
        comoRol(Roles.CHOFER);
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.of(chofer));
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                eq(empresa.getId()),
                eq(EnumSet.allOf(EstadoGuia.class)),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
        verify(servicio.guiaRepositorio, never()).porEmpresa(
            any(),
            any(),
            any(),
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void elChoferNoEncuentraLaEmpresaParaLaQueNoTrabaja() {
        comoRol(Roles.CHOFER);
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.empty());

        ExcepcionNegocio e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.listarPorEmpresa(
                    empresa.getId(),
                    null,
                    null,
                    null,
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void elChoferListaTodasSusGuiasConElDetalle() {
        comoRol(Roles.CHOFER);
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                isNull(),
                eq(EnumSet.allOf(EstadoGuia.class)),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<DetalleGuiaDto> resultado = servicio.listarMias(
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.totalElements());
        DetalleGuiaDto detalle = resultado.content().get(0);
        assertEquals(guia.getId(), detalle.id());
        assertEquals(MONTEVIDEO, detalle.ubicacionOrigen());
    }

    @Test
    void elChoferFiltraSusGuiasPorEmpresa() {
        comoRol(Roles.CHOFER);
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                eq(empresa.getId()),
                any(),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<DetalleGuiaDto> resultado = servicio.listarMias(
            empresa.getId(),
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
        verify(servicio.choferRepositorio, never()).deEmpresa(any(), any());
    }

    @Test
    void lasVigentesExcluyenFinalizadasYNoRealizadas() {
        comoRol(Roles.CHOFER);
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                isNull(),
                eq(
                    EnumSet.of(
                        EstadoGuia.INCOMPLETA,
                        EstadoGuia.PENDIENTE,
                        EstadoGuia.EN_CURSO
                    )
                ),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<DetalleGuiaDto> resultado = servicio.listarMias(
            null,
            true,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void lasNoVigentesSonFinalizadasYNoRealizadas() {
        comoRol(Roles.CHOFER);
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                isNull(),
                eq(EnumSet.of(EstadoGuia.FINALIZADA, EstadoGuia.NO_REALIZADA)),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<DetalleGuiaDto> resultado = servicio.listarMias(
            null,
            false,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void lasNoVigentesSeFiltranDesdeUnaFecha() {
        comoRol(Roles.CHOFER);
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                isNull(),
                eq(EnumSet.of(EstadoGuia.FINALIZADA, EstadoGuia.NO_REALIZADA)),
                eq(LocalDate.of(2026, 9, 27)),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<DetalleGuiaDto> resultado = servicio.listarMias(
            null,
            false,
            "2026-09-27",
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void rechazaUnaFechaDesdeInvalida() {
        comoRol(Roles.CHOFER);

        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listarMias(
                    null,
                    false,
                    "27/09/2026",
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.FECHA_INVALIDA, e.codigo());
    }

    @Test
    void noControlaLosViajesDelDiaAlAsignarChoferYVehiculo() {
        // Se permite asignarlos aunque ya tengan otro viaje ese dia: la
        // pantalla avisa, pero decide el encargado
        DetalleGuiaDto detalle = servicio.crearGuia(
            datos(vehiculo.getId(), chofer.getUsuario().getId())
        );

        assertEquals("PENDIENTE", detalle.estado());
        verify(servicio.guiaRepositorio, never()).choferesConGuia(any(), any());
        verify(servicio.guiaRepositorio, never()).vehiculosConGuia(
            any(),
            any()
        );
    }

    @Test
    void listaLosVehiculosConLaCantidadDeViajesQueYaTienenEseDia() {
        Vehiculo libre = habilitado("LIB1234", "20000");
        when(
            servicio.vehiculoRepositorio.todosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(vehiculo, libre));
        when(
            servicio.guiaRepositorio.vehiculosConGuia(HOY.plusDays(1), null)
        ).thenReturn(List.of(vehiculo.getId(), vehiculo.getId()));

        List<ResumenVehiculoDto> disponibles = servicio.vehiculosDisponibles(
            empresa.getId(),
            HOY.plusDays(1).toString(),
            new BigDecimal("15000"),
            null
        );

        assertEquals(2, disponibles.size());
        assertEquals(vehiculo.getId(), disponibles.get(0).id());
        assertEquals(2, disponibles.get(0).viajesEseDia());
        assertEquals(libre.getId(), disponibles.get(1).id());
        assertEquals(0, disponibles.get(1).viajesEseDia());
    }

    @Test
    void listaSoloLosVehiculosHabilitadosParaLaFechaYElPeso() {
        Vehiculo chico = habilitado("CHI1234", "10000");
        Vehiculo sinItv = habilitado("ITV1234", "20000");
        sinItv.setInspeccionTecnicaVehicular(null);
        Vehiculo pncVencido = habilitado("PNC1234", "20000");
        PermisoNacionalDeCirculacion vencido = conId(
            new PermisoNacionalDeCirculacion()
        );
        vencido.setFechaVencimiento(HOY);
        pncVencido.setPermisoNacionalDeCirculacion(vencido);
        vehiculo.setMatricula("SBA1234");
        when(
            servicio.vehiculoRepositorio.todosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(chico, sinItv, pncVencido, vehiculo));

        List<ResumenVehiculoDto> disponibles = servicio.vehiculosDisponibles(
            empresa.getId(),
            HOY.plusDays(1).toString(),
            new BigDecimal("15000"),
            null
        );

        assertEquals(1, disponibles.size());
        assertEquals(vehiculo.getId(), disponibles.get(0).id());
        assertEquals("SBA1234", disponibles.get(0).matricula());
        assertEquals(new BigDecimal("20000"), disponibles.get(0).capacidad());
    }

    @Test
    void noListaVehiculosDeUnaEmpresaAjena() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        ExcepcionNegocio e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.vehiculosDisponibles(
                    empresa.getId(),
                    HOY.toString(),
                    BigDecimal.ONE,
                    null
                )
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verifyNoInteractions(servicio.vehiculoRepositorio);
    }

    @Test
    void rechazaUnaFechaMalFormadaAlListarVehiculos() {
        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.vehiculosDisponibles(
                    empresa.getId(),
                    "13/10/2026",
                    BigDecimal.ONE,
                    null
                )
        );
        assertEquals(CodigoError.FECHA_INVALIDA, e.codigo());
    }

    @Test
    void listaTodosLosChoferesConLaCantidadDeViajesQueYaTienenEseDia() {
        Usuario usuarioLibre = conId(new Usuario());
        usuarioLibre.setCi("12345678");
        usuarioLibre.setNombre("Ana");
        usuarioLibre.setApellido("Perez");
        Chofer libre = conId(new Chofer());
        libre.setUsuario(usuarioLibre);
        Usuario usuarioOcupado = chofer.getUsuario();
        usuarioOcupado.setCi("87654321");
        usuarioOcupado.setNombre("Carlos");
        usuarioOcupado.setApellido("Gomez");
        when(
            servicio.choferRepositorio.activosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(chofer, libre));
        when(
            servicio.guiaRepositorio.choferesConGuia(HOY.plusDays(1), null)
        ).thenReturn(List.of(usuarioOcupado.getId()));

        List<ChoferDisponibleDto> disponibles = servicio.choferesDisponibles(
            empresa.getId(),
            HOY.plusDays(1).toString(),
            null
        );

        assertEquals(
            List.of(
                new ChoferDisponibleDto(
                    usuarioOcupado.getId(),
                    "87654321",
                    "Carlos",
                    "Gomez",
                    1
                ),
                new ChoferDisponibleDto(
                    usuarioLibre.getId(),
                    "12345678",
                    "Ana",
                    "Perez",
                    0
                )
            ),
            disponibles
        );
    }

    @Test
    void noOfreceVehiculosNiChoferesDeUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(Instant.parse("2026-10-01T12:00:00Z"));

        rechaza(
            ConflictoException.class,
            CodigoError.EMPRESA_DADA_DE_BAJA,
            () ->
                servicio.vehiculosDisponibles(
                    empresa.getId(),
                    HOY.plusDays(1).toString(),
                    new BigDecimal("15000"),
                    null
                )
        );
        rechaza(
            ConflictoException.class,
            CodigoError.EMPRESA_DADA_DE_BAJA,
            () ->
                servicio.choferesDisponibles(
                    empresa.getId(),
                    HOY.plusDays(1).toString(),
                    null
                )
        );
    }

    @Test
    void noListaChoferesDeUnaEmpresaAjena() {
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.choferesDisponibles(empresa.getId(), HOY.toString(), null)
        );
        verifyNoInteractions(servicio.choferRepositorio);
    }

    // Filtros del listado y datos de la asignacion

    @Test
    void elListadoSinFiltrosPideTodosLosEstadosYNoFiltraPorTexto() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                eq(EnumSet.allOf(EstadoGuia.class)),
                any(),
                any(),
                eq("%"),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            "  ",
            List.of(),
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void elListadoFiltraPorEstadosYTextoSinTildes() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                eq(EnumSet.of(EstadoGuia.PENDIENTE, EstadoGuia.EN_CURSO)),
                any(),
                any(),
                eq("%paysandu%"),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            " Paysandú ",
            List.of("pendiente", "EN_CURSO"),
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void elListadoFiltraPorRubroYTipoDeCarga() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                eq(EnumSet.allOf(EstadoGuia.class)),
                eq(EnumSet.of(Rubro.FORESTAL)),
                eq(EnumSet.of(TipoCarga.GRANEL, TipoCarga.REFRIGERADA)),
                eq("%"),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            List.of("forestal"),
            List.of("GRANEL", "REFRIGERADA"),
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void elListadoRechazaUnRubroOTipoDeCargaInexistente() {
        ExcepcionNegocio rubro = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listarPorEmpresa(
                    empresa.getId(),
                    null,
                    null,
                    List.of("NINGUNO"),
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.RUBRO_INVALIDO, rubro.codigo());
        ExcepcionNegocio tipo = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listarPorEmpresa(
                    empresa.getId(),
                    null,
                    null,
                    null,
                    List.of("NINGUNO"),
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.TIPO_CARGA_INVALIDO, tipo.codigo());
        verifyNoInteractions(servicio.guiaRepositorio);
    }

    @Test
    void elListadoRechazaUnEstadoInexistente() {
        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listarPorEmpresa(
                    empresa.getId(),
                    null,
                    List.of("PENDIENTE", "PERDIDA"),
                    null,
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.ESTADO_GUIA_INVALIDO, e.codigo());
        verifyNoInteractions(servicio.guiaRepositorio);
    }

    @Test
    void elChoferTambienFiltraPorEstado() {
        comoRol(Roles.CHOFER);
        when(servicio.accesoEmpresa.esEncargadoDe(empresa.getId())).thenReturn(
            false
        );
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.of(chofer));
        when(
            servicio.guiaRepositorio.deChofer(
                eq(USUARIO_ID),
                eq(empresa.getId()),
                eq(EnumSet.of(EstadoGuia.PENDIENTE)),
                isNull(),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            "ignorado",
            List.of("PENDIENTE"),
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
    }

    @Test
    void elListadoTraeLaMatriculaYElNombreDelChoferEnUnaSolaConsulta() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(pagina());
        when(
            servicio.guiaRepositorio.asignaciones(List.of(guia.getId()))
        ).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "SBA1234", "Carlos", "Gomez")
            )
        );

        ResumenGuiaDto resumen = servicio
            .listarPorEmpresa(
                empresa.getId(),
                null,
                null,
                null,
                null,
                PageRequest.ofPage(1),
                List.of()
            )
            .content()
            .getFirst();

        assertEquals("SBA1234", resumen.vehiculoMatricula());
        assertEquals("Carlos", resumen.choferNombre());
        assertEquals("Gomez", resumen.choferApellido());
    }

    @Test
    void unaPaginaVaciaNoConsultaLasAsignaciones() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
            )
        ).thenReturn(new PageRecord<>(PageRequest.ofPage(1), List.of(), 0));

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            null,
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(0, resultado.content().size());
        verify(servicio.guiaRepositorio, never()).asignaciones(any());
    }

    @Test
    void elDetalleTraeLaMatriculaYElNombreDelChofer() {
        when(
            servicio.guiaRepositorio.asignaciones(List.of(guia.getId()))
        ).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "SBA1234", "Carlos", "Gomez")
            )
        );

        DetalleGuiaDto detalle = servicio.obtener(guia.getId());

        assertEquals("SBA1234", detalle.vehiculoMatricula());
        assertEquals("Carlos", detalle.choferNombre());
        assertEquals("Gomez", detalle.choferApellido());
    }

    @Test
    void elDetalleDeUnaGuiaSinAsignarNoTieneMatriculaNiChofer() {
        when(
            servicio.guiaRepositorio.asignaciones(List.of(guia.getId()))
        ).thenReturn(
            List.of(new AsignacionGuia(guia.getId(), null, null, null))
        );

        DetalleGuiaDto detalle = servicio.obtener(guia.getId());

        assertNull(detalle.vehiculoMatricula());
        assertNull(detalle.choferNombre());
    }

    @Test
    void alModificarNoCuentaLaPropiaGuiaEnLosViajesDelDia() {
        Usuario usuario = chofer.getUsuario();
        when(
            servicio.choferRepositorio.activosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(chofer));
        when(
            servicio.vehiculoRepositorio.todosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(vehiculo));
        when(
            servicio.guiaRepositorio.choferesConGuia(
                HOY.plusDays(1),
                guia.getId()
            )
        ).thenReturn(List.of());
        when(
            servicio.guiaRepositorio.vehiculosConGuia(
                HOY.plusDays(1),
                guia.getId()
            )
        ).thenReturn(List.of());

        List<ChoferDisponibleDto> choferes = servicio.choferesDisponibles(
            empresa.getId(),
            HOY.plusDays(1).toString(),
            guia.getId()
        );
        List<ResumenVehiculoDto> vehiculos = servicio.vehiculosDisponibles(
            empresa.getId(),
            HOY.plusDays(1).toString(),
            new BigDecimal("15000"),
            guia.getId()
        );

        assertEquals(usuario.getId(), choferes.getFirst().id());
        assertEquals(0, choferes.getFirst().viajesEseDia());
        assertEquals(0, vehiculos.getFirst().viajesEseDia());
        verify(servicio.guiaRepositorio, never()).choferesConGuia(
            any(),
            isNull()
        );
        verify(servicio.guiaRepositorio, never()).vehiculosConGuia(
            any(),
            isNull()
        );
    }

    @Test
    void elFuncionarioListaTodasLasGuiasConSuEmpresaYAsignacion() {
        empresa.setNombre("Transportes del Este");
        when(
            servicio.guiaRepositorio.todasConBusqueda(
                eq(EnumSet.of(EstadoGuia.PENDIENTE)),
                eq(EnumSet.of(Rubro.ALIMENTOS)),
                eq(EnumSet.allOf(TipoCarga.class)),
                eq("%sab%"),
                any(),
                any()
            )
        ).thenReturn(pagina());
        when(
            servicio.guiaRepositorio.asignaciones(List.of(guia.getId()))
        ).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "SAB1234", "Carlos", "Gomez")
            )
        );

        Page<ResumenGuiaFuncionarioDto> resultado = servicio.listarTodas(
            " SAB ",
            List.of("pendiente"),
            List.of("alimentos"),
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        ResumenGuiaFuncionarioDto resumen = resultado.content().getFirst();
        assertEquals(guia.getId(), resumen.id());
        assertEquals(empresa.getId(), resumen.empresaId());
        assertEquals("Transportes del Este", resumen.empresaNombre());
        assertEquals("SAB1234", resumen.vehiculoMatricula());
        assertEquals("Carlos", resumen.choferNombre());
    }

    @Test
    void elListadoDeTodasRechazaUnEstadoInexistente() {
        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.listarTodas(
                    null,
                    List.of("PERDIDA"),
                    null,
                    null,
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.ESTADO_GUIA_INVALIDO, e.codigo());
        verifyNoInteractions(servicio.guiaRepositorio);
    }

    @Test
    void sinBusquedaNoFiltraPorTexto() {
        when(
            servicio.guiaRepositorio.todas(any(), any(), any(), any(), any())
        ).thenReturn(pagina());

        servicio.listarTodas(
            "  ",
            null,
            null,
            null,
            PageRequest.ofPage(1),
            List.of()
        );

        verify(servicio.guiaRepositorio).todas(
            eq(EnumSet.allOf(EstadoGuia.class)),
            eq(EnumSet.allOf(Rubro.class)),
            eq(EnumSet.allOf(TipoCarga.class)),
            any(),
            any()
        );
        verify(servicio.guiaRepositorio, never()).todasConBusqueda(
            any(),
            any(),
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void conAsignacionesRepetidasDeUnaGuiaUsaLaPrimera() {
        when(
            servicio.guiaRepositorio.todas(any(), any(), any(), any(), any())
        ).thenReturn(pagina());
        when(servicio.guiaRepositorio.asignaciones(any())).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "SAB1234", "Carlos", "Gomez"),
                new AsignacionGuia(guia.getId(), "XYZ9876", "Ana", "Perez")
            )
        );

        ResumenGuiaFuncionarioDto resumen = servicio
            .listarTodas(
                null,
                null,
                null,
                null,
                PageRequest.ofPage(1),
                List.of()
            )
            .content()
            .getFirst();

        assertEquals("SAB1234", resumen.vehiculoMatricula());
    }

    @Test
    void losFiltrosIgnoranValoresVaciosONulos() {
        assertEquals(
            EnumSet.of(EstadoGuia.PENDIENTE),
            GuiaServicio.parsearEstados(Arrays.asList(null, " ", "pendiente"))
        );
        assertEquals(
            EnumSet.allOf(EstadoGuia.class),
            GuiaServicio.parsearEstados(Arrays.asList(null, ""))
        );
        assertEquals(
            EnumSet.of(Rubro.FORESTAL),
            GuiaServicio.parsearRubros(Arrays.asList(null, "", "forestal"))
        );
        assertEquals(
            EnumSet.allOf(TipoCarga.class),
            GuiaServicio.parsearTiposCarga(Arrays.asList(" ", null))
        );
    }

    @Test
    void rechazaRutaConDemasiadosPuntos() {
        Coordinate[] puntos = new Coordinate[GuiaServicio.MAXIMO_PUNTOS_RUTA +
            1];
        for (int i = 0; i < puntos.length; i++) {
            puntos[i] = new Coordinate(
                MONTEVIDEO.longitud() + i * 0.0001,
                MONTEVIDEO.latitud()
            );
        }
        RutaGuiaDto ruta = new RutaGuiaDto(
            Polilineas.codificar(
                new GeometryFactory().createLineString(puntos)
            ),
            BigDecimal.ONE,
            1
        );

        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () -> GuiaServicio.trazado(ruta, MONTEVIDEO, SALTO)
        );
        assertEquals(CodigoError.RUTA_INVALIDA, e.codigo());
        assertTrue(e.getMessage().contains("mas de"));
    }

    @Test
    void rechazaRutaConCoordenadasFueraDeRango() {
        RutaGuiaDto ruta = new RutaGuiaDto(
            Polilineas.codificar(
                new GeometryFactory().createLineString(new Coordinate[] {
                    new Coordinate(MONTEVIDEO.longitud(), MONTEVIDEO.latitud()),
                    new Coordinate(-56.0, 95.0),
                    new Coordinate(SALTO.longitud(), SALTO.latitud()),
                })
            ),
            BigDecimal.ONE,
            1
        );

        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () -> GuiaServicio.trazado(ruta, MONTEVIDEO, SALTO)
        );
        assertEquals(CodigoError.RUTA_INVALIDA, e.codigo());
        assertTrue(e.getMessage().contains("coordenadas invalidas"));
    }

    @Test
    void rechazaRutaConLongitudFueraDeRango() {
        RutaGuiaDto ruta = new RutaGuiaDto(
            Polilineas.codificar(
                new GeometryFactory().createLineString(new Coordinate[] {
                    new Coordinate(MONTEVIDEO.longitud(), MONTEVIDEO.latitud()),
                    new Coordinate(-190.0, -33.0),
                    new Coordinate(SALTO.longitud(), SALTO.latitud()),
                })
            ),
            BigDecimal.ONE,
            1
        );

        ExcepcionNegocio e = assertThrows(
            ValidacionNegocioException.class,
            () -> GuiaServicio.trazado(ruta, MONTEVIDEO, SALTO)
        );
        assertEquals(CodigoError.RUTA_INVALIDA, e.codigo());
    }

    /** Vehiculo de la empresa con ITV y PNC vigentes. */
    private Vehiculo habilitado(String matricula, String capacidad) {
        Vehiculo v = conId(new Vehiculo());
        v.setMatricula(matricula);
        v.setEmpresa(empresa);
        v.setCapacidad(new BigDecimal(capacidad));
        v.setInspeccionTecnicaVehicular(itv);
        v.setPermisoNacionalDeCirculacion(pnc);
        return v;
    }

    /** El caller pasa a tener solo ese rol. */
    private void comoRol(String rol) {
        when(servicio.contexto.isCallerInRole(anyString())).thenAnswer(i ->
            rol.equals(i.getArgument(0))
        );
    }

    private Page<Guia> pagina() {
        return new PageRecord<>(PageRequest.ofPage(1), List.of(guia), 1);
    }

    private ModificarGuiaDto modificacionValida() {
        return modificacion(HOY.plusDays(1), null, null);
    }

    private ModificarGuiaDto modificacion(
        LocalDate fecha,
        UUID vehiculoId,
        UUID choferId
    ) {
        return new ModificarGuiaDto(
            "alimentos",
            "general",
            new BigDecimal("15000"),
            fecha,
            "Montevideo",
            " Paysandu ",
            MONTEVIDEO,
            PAYSANDU,
            ruta(MONTEVIDEO, PAYSANDU),
            vehiculoId,
            choferId
        );
    }

    private void rechaza(
        Class<? extends ExcepcionNegocio> tipo,
        CodigoError codigo,
        Executable accion
    ) {
        ExcepcionNegocio e = assertThrows(tipo, accion);
        assertEquals(codigo, e.codigo());
        verify(servicio.guiaRepositorio, never()).insert(any());
        verify(servicio.guiaRepositorio, never()).update(any());
    }

    private void rechazaRuta(RutaGuiaDto ruta) {
        rechaza(
            ValidacionNegocioException.class,
            CodigoError.RUTA_INVALIDA,
            () -> servicio.crearGuia(conRuta(ruta))
        );
        verify(servicio.rutaGuiaRepositorio, never()).save(any());
    }

    private CrearGuiaDto conRuta(RutaGuiaDto ruta) {
        CrearGuiaDto d = datos(null, null);
        return new CrearGuiaDto(
            d.empresaId(),
            d.rubroCliente(),
            d.tipoCarga(),
            d.pesoCarga(),
            d.fecha(),
            d.origen(),
            d.destino(),
            d.ubicacionOrigen(),
            d.ubicacionDestino(),
            ruta,
            null,
            null
        );
    }

    /** Ruta de tres puntos de origen a destino, pasando por el medio. */
    private static RutaGuiaDto ruta(
        CoordenadaDto origen,
        CoordenadaDto destino
    ) {
        GeometryFactory fabrica = new GeometryFactory();
        Coordinate desde = new Coordinate(origen.longitud(), origen.latitud());
        Coordinate hasta = new Coordinate(
            destino.longitud(),
            destino.latitud()
        );
        Coordinate medio = new Coordinate(
            (desde.getX() + hasta.getX()) / 2,
            (desde.getY() + hasta.getY()) / 2
        );
        return new RutaGuiaDto(
            Polilineas.codificar(
                fabrica.createLineString(new Coordinate[] {
                    desde,
                    medio,
                    hasta,
                })
            ),
            new BigDecimal("512.347"),
            22140
        );
    }

    private CrearGuiaDto datos(UUID vehiculoId, UUID choferId) {
        return armar(HOY.plusDays(1), vehiculoId, choferId);
    }

    private CrearGuiaDto conFecha(LocalDate fecha) {
        return armar(fecha, null, null);
    }

    private CrearGuiaDto conVehiculoYFecha(LocalDate fecha) {
        return armar(fecha, vehiculo.getId(), null);
    }

    private CrearGuiaDto armar(
        LocalDate fecha,
        UUID vehiculoId,
        UUID choferId
    ) {
        return new CrearGuiaDto(
            empresa.getId(),
            " alimentos ",
            "General",
            new BigDecimal("15000"),
            fecha,
            " Montevideo ",
            "Salto",
            MONTEVIDEO,
            SALTO,
            ruta(MONTEVIDEO, SALTO),
            vehiculoId,
            choferId
        );
    }
}
