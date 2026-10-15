package uy.carga.tse.logica.guia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.guia.CoordenadaDto;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.comun.Coordenadas;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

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
    void permiteModificarLaGuiaDeHoy() {
        guia.setFecha(HOY);

        DetalleGuiaDto detalle = servicio.modificarGuia(
            guia.getId(),
            modificacion(HOY, null, null)
        );

        assertEquals(HOY, detalle.fecha());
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
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(guia.getId(), resultado.content().getFirst().id());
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
                servicio.listarPorEmpresa(id, PageRequest.ofPage(1), List.of())
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void elEncargadoListaTodasLasGuiasDeSuEmpresa() {
        when(
            servicio.guiaRepositorio.porEmpresa(
                eq(empresa.getId()),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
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
            servicio.guiaRepositorio.porEmpresaYChofer(
                eq(empresa.getId()),
                eq(USUARIO_ID),
                any(),
                any()
            )
        ).thenReturn(pagina());

        Page<ResumenGuiaDto> resultado = servicio.listarPorEmpresa(
            empresa.getId(),
            PageRequest.ofPage(1),
            List.of()
        );

        assertEquals(1, resultado.content().size());
        verify(servicio.guiaRepositorio, never()).porEmpresa(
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
                    PageRequest.ofPage(1),
                    List.of()
                )
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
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
            vehiculoId,
            choferId
        );
    }
}
