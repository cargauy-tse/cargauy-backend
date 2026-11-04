package uy.carga.tse.logica.vehiculo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.vehiculo.CrearVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.DetalleItvDto;
import uy.carga.tse.datatypes.vehiculo.DetallePncDto;
import uy.carga.tse.datatypes.vehiculo.DetalleVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.FiltroPesajesParams;
import uy.carga.tse.datatypes.vehiculo.ModificarVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajeVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.PesajesVehiculoDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarItvDto;
import uy.carga.tse.datatypes.vehiculo.ReemplazarPncDto;
import uy.carga.tse.datatypes.vehiculo.ResumenVehiculoDto;
import uy.carga.tse.entidades.Archivo;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EntidadBase;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.InspeccionTecnicaVehicular;
import uy.carga.tse.entidades.PermisoNacionalDeCirculacion;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.logica.archivos.Adjuntos;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.empresa.AccesoEmpresa;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;
import uy.carga.tse.logica.guia.AsignacionGuia;
import uy.carga.tse.logica.guia.GuiaMapperImpl;
import uy.carga.tse.logica.guia.GuiaRepositorio;
import uy.carga.tse.logica.pesaje.ConsultaPesajes;
import uy.carga.tse.logica.pesaje.Pesaje;
import uy.carga.tse.logica.pesaje.SistemaBalanzas;
import uy.carga.tse.logica.usuario.ChoferRepositorio;

class VehiculoServicioTest {

    private static final ReemplazarItvDto DATOS_ITV = new ReemplazarItvDto(
        "2027-12-31"
    );
    private static final ReemplazarPncDto DATOS_PNC = new ReemplazarPncDto(
        " PNC-123 ",
        "2028-06-30"
    );
    private static final ArchivoSubido SUBIDO = new ArchivoSubido(
        "documento.pdf",
        new ByteArrayInputStream(new byte[0])
    );

    private static final UUID USUARIO_ID = UUID.randomUUID();

    private static final String URL_ARCHIVO =
        "http://localhost:8080/api/archivos/firmado";

    private final VehiculoServicio servicio = new VehiculoServicio();
    private final Empresa empresa = conId(new Empresa());
    private final Vehiculo vehiculo = conId(new Vehiculo());

    @BeforeEach
    void preparar() {
        vehiculo.setEmpresa(empresa);
        servicio.vehiculoRepositorio = mock(VehiculoRepositorio.class);
        servicio.empresaRepositorio = mock(EmpresaRepositorio.class);
        servicio.itvRepositorio = mock(ItvRepositorio.class);
        servicio.pncRepositorio = mock(PncRepositorio.class);
        servicio.servicioArchivos = mock(ArchivoServicioLocal.class);
        servicio.accesoEmpresa = mock(AccesoEmpresa.class);
        servicio.choferRepositorio = mock(ChoferRepositorio.class);
        servicio.guiaRepositorio = mock(GuiaRepositorio.class);
        servicio.guiaMapper = new GuiaMapperImpl();
        servicio.contexto = mock(SessionContext.class);
        servicio.vehiculoMapper = new VehiculoMapperImpl();
        servicio.balanzas = mock(SistemaBalanzas.class);

        Principal caller = () -> USUARIO_ID.toString();
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        // Por defecto el caller ve y gestiona cualquier vehiculo
        comoRol(Roles.ADMINISTRADOR);

        when(
            servicio.vehiculoRepositorio.findById(vehiculo.getId())
        ).thenReturn(Optional.of(vehiculo));
        when(
            servicio.servicioArchivos.adjuntos(
                anyString(),
                any(EntidadBase[].class)
            )
        ).thenReturn(Adjuntos.vacio());
        when(servicio.empresaRepositorio.findById(empresa.getId())).thenReturn(
            Optional.of(empresa)
        );
        when(servicio.vehiculoRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.vehiculoRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
        when(servicio.itvRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.itvRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
        when(servicio.pncRepositorio.insert(any())).thenAnswer(i ->
            conId(i.getArgument(0))
        );
        when(servicio.pncRepositorio.update(any())).thenAnswer(i ->
            i.getArgument(0)
        );
    }

    @Test
    void noDaDeAltaVehiculosEnUnaEmpresaDadaDeBaja() {
        empresa.setFechaBaja(Instant.parse("2026-10-01T12:00:00Z"));
        when(servicio.empresaRepositorio.findById(empresa.getId())).thenReturn(
            Optional.of(empresa)
        );
        CrearVehiculoDto dto = new CrearVehiculoDto(
            "abc1234",
            "Volvo",
            "FH",
            new BigDecimal("10000"),
            new BigDecimal("20000"),
            empresa.getId()
        );

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearVehiculo(dto)
        );

        assertEquals(CodigoError.EMPRESA_DADA_DE_BAJA, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).insert(any());
    }

    @Test
    void creaLaItvSiNoTiene() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");

        DetalleItvDto detalle = servicio.reemplazarItv(
            vehiculo.getId(),
            DATOS_ITV,
            SUBIDO
        );

        assertEquals(LocalDate.of(2027, 12, 31), detalle.fechaVencimiento());
        assertEquals("documento.pdf", detalle.nombreArchivo());
        assertEquals(URL_ARCHIVO, detalle.urlArchivo());
        verify(servicio.itvRepositorio).insert(any());
        verify(servicio.itvRepositorio, never()).update(any());
    }

    @Test
    void reemplazaLaPncExistente() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        PermisoNacionalDeCirculacion existente = conId(
            new PermisoNacionalDeCirculacion()
        );
        existente.setVehiculo(vehiculo);
        vehiculo.setPermisoNacionalDeCirculacion(existente);

        DetallePncDto detalle = servicio.reemplazarPnc(
            vehiculo.getId(),
            DATOS_PNC,
            SUBIDO
        );

        assertEquals(existente.getId(), detalle.id());
        assertEquals("PNC-123", detalle.numero());
        assertEquals(LocalDate.of(2028, 6, 30), detalle.fechaVencimiento());
        verify(servicio.pncRepositorio).update(existente);
        verify(servicio.pncRepositorio, never()).insert(any());
        verify(servicio.servicioArchivos).reemplazar(
            existente,
            PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO,
            SUBIDO
        );
    }

    @Test
    void rechazaArchivosQueNoSonPdf() {
        comoEncargado(true);
        archivoSubidoDeTipo("image/png");

        assertThrows(ValidacionNegocioException.class, () ->
            servicio.reemplazarItv(vehiculo.getId(), DATOS_ITV, SUBIDO)
        );
        assertThrows(ValidacionNegocioException.class, () ->
            servicio.reemplazarPnc(vehiculo.getId(), DATOS_PNC, SUBIDO)
        );
    }

    @Test
    void respondeNoEncontradoAlEncargadoDeOtraEmpresa() {
        comoEncargado(false);

        RecursoNoEncontradoException itv = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.reemplazarItv(vehiculo.getId(), DATOS_ITV, SUBIDO)
        );
        RecursoNoEncontradoException pnc = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.reemplazarPnc(vehiculo.getId(), DATOS_PNC, SUBIDO)
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, itv.codigo());
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, pnc.codigo());
        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.itvRepositorio, never()).insert(any());
        verify(servicio.pncRepositorio, never()).insert(any());
    }

    @Test
    void patronBusquedaIgnoraMayusculasTildesYComodines() {
        assertEquals("%", VehiculoServicio.patronBusqueda(null));
        assertEquals("%", VehiculoServicio.patronBusqueda("  "));
        assertEquals("%perez%", VehiculoServicio.patronBusqueda(" PÉrez "));
        assertEquals("%a\\%b\\_c%", VehiculoServicio.patronBusqueda("a%b_c"));
    }

    @Test
    void listarPorEmpresaExigeAcceso() {
        doThrow(
            new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada"
            )
        )
            .when(servicio.accesoEmpresa)
            .exigirAcceso(empresa.getId());

        assertThrows(RecursoNoEncontradoException.class, () ->
            servicio.listarPorEmpresa(
                empresa.getId(),
                null,
                PageRequest.ofPage(1),
                List.of()
            )
        );
        verify(servicio.vehiculoRepositorio, never()).porEmpresa(
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void obtenerIncluyeItvYPncConSusUrls() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        vehiculo.setInspeccionTecnicaVehicular(itv);
        PermisoNacionalDeCirculacion pnc = conId(
            new PermisoNacionalDeCirculacion()
        );
        pnc.setNumero("PNC-123");
        vehiculo.setPermisoNacionalDeCirculacion(pnc);
        // ITV y PNC comparten el nombre de la relacion: una sola consulta
        when(
            servicio.servicioArchivos.adjuntos(
                InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO,
                itv,
                pnc
            )
        ).thenReturn(
            Adjuntos.vacio()
                .con(
                    itv,
                    InspeccionTecnicaVehicular.ADJUNTO_ARCHIVO,
                    archivo("itv.pdf"),
                    URL_ARCHIVO + "/itv.pdf"
                )
                .con(
                    pnc,
                    PermisoNacionalDeCirculacion.ADJUNTO_ARCHIVO,
                    archivo("pnc.pdf"),
                    URL_ARCHIVO + "/pnc.pdf"
                )
        );

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(itv.getId(), detalle.itv().id());
        assertEquals("itv.pdf", detalle.itv().nombreArchivo());
        assertEquals(URL_ARCHIVO + "/itv.pdf", detalle.itv().urlArchivo());
        assertEquals(pnc.getId(), detalle.pnc().id());
        assertEquals("PNC-123", detalle.pnc().numero());
        assertEquals("pnc.pdf", detalle.pnc().nombreArchivo());
        assertEquals(URL_ARCHIVO + "/pnc.pdf", detalle.pnc().urlArchivo());
    }

    @Test
    void obtenerIncluyeLasGuiasDelVehiculo() {
        Guia guia = conId(new Guia());
        guia.setEmpresa(empresa);
        guia.setVehiculo(vehiculo);
        guia.setFecha(LocalDate.of(2026, 10, 21));
        guia.setEstado(EstadoGuia.PENDIENTE);
        guia.setRubroCliente(Rubro.values()[0]);
        guia.setTipoCarga(TipoCarga.values()[0]);
        when(
            servicio.guiaRepositorio.deVehiculo(
                vehiculo.getId(),
                EstadoGuia.TODAS
            )
        ).thenReturn(List.of(guia));

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(1, detalle.guias().size());
        assertEquals(guia.getId(), detalle.guias().get(0).id());
    }

    @Test
    void obtenerSinGuiasDevuelveListaVacia() {
        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(List.of(), detalle.guias());
    }

    @Test
    void elChoferNoVeLasGuiasDelVehiculo() {
        comoRol(Roles.CHOFER);
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.of(new Chofer()));

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(List.of(), detalle.guias());
        verify(servicio.guiaRepositorio, never()).deVehiculo(any(), any());
    }

    @Test
    void obtenerSinItvNiPncNoLosIncluye() {
        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertNull(detalle.itv());
        assertNull(detalle.pnc());
        verify(servicio.servicioArchivos, never()).url(any());
    }

    @Test
    void obtenerItvSinArchivoNoTieneUrl() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        vehiculo.setInspeccionTecnicaVehicular(itv);

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals(itv.getId(), detalle.itv().id());
        assertNull(detalle.itv().nombreArchivo());
        assertNull(detalle.itv().urlArchivo());
        verify(servicio.servicioArchivos, never()).url(any());
    }

    @Test
    void elEncargadoCreaVehiculosEnSuEmpresa() {
        comoEncargado(true);

        DetalleVehiculoDto detalle = servicio.crearVehiculo(creacion());

        assertEquals("ABC1234", detalle.matricula());
        verify(servicio.vehiculoRepositorio).insert(any());
    }

    @Test
    void respondeEmpresaNoEncontradaAlEncargadoQueCreaEnOtraEmpresa() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.crearVehiculo(creacion())
        );
        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).insert(any());
    }

    @Test
    void noDaDeAltaUnVehiculoConUnaMatriculaEnUso() {
        comoEncargado(true);
        when(
            servicio.vehiculoRepositorio.existeMatricula("ABC1234")
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.crearVehiculo(creacion())
        );
        assertEquals(CodigoError.MATRICULA_EN_USO, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).insert(any());
    }

    @Test
    void elEncargadoModificaLosVehiculosDeSuEmpresa() {
        comoEncargado(true);

        DetalleVehiculoDto detalle = servicio.modificarVehiculo(
            vehiculo.getId(),
            modificacion()
        );

        assertEquals("XYZ9876", detalle.matricula());
        verify(servicio.vehiculoRepositorio).update(vehiculo);
    }

    @Test
    void respondeNoEncontradoAlEncargadoQueModificaUnVehiculoAjeno() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.modificarVehiculo(vehiculo.getId(), modificacion())
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).update(any());
    }

    @Test
    void noModificaUnVehiculoConLaMatriculaDeOtro() {
        comoEncargado(true);
        String matriculaOriginal = vehiculo.getMatricula();
        when(
            servicio.vehiculoRepositorio.existeMatriculaEnOtro(
                "XYZ9876",
                vehiculo.getId()
            )
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.modificarVehiculo(vehiculo.getId(), modificacion())
        );
        assertEquals(CodigoError.MATRICULA_EN_USO, e.codigo());
        assertEquals(matriculaOriginal, vehiculo.getMatricula());
        verify(servicio.vehiculoRepositorio, never()).update(any());
    }

    @Test
    void elEncargadoVeLosVehiculosDeSuEmpresa() {
        comoEncargado(true);

        assertEquals(vehiculo.getId(), servicio.obtener(vehiculo.getId()).id());
    }

    @Test
    void respondeNoEncontradoAlEncargadoDeOtraEmpresaQueObtiene() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtener(vehiculo.getId())
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void elFuncionarioVeCualquierVehiculo() {
        comoRol(Roles.FUNCIONARIO);

        assertEquals(vehiculo.getId(), servicio.obtener(vehiculo.getId()).id());
        verify(servicio.accesoEmpresa, never()).esEncargadoDe(any());
    }

    @Test
    void elChoferVeLosVehiculosDeLasEmpresasParaLasQueTrabaja() {
        comoRol(Roles.CHOFER);
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.of(new Chofer()));

        assertEquals(vehiculo.getId(), servicio.obtener(vehiculo.getId()).id());
    }

    @Test
    void respondeNoEncontradoAlChoferDeOtraEmpresa() {
        comoRol(Roles.CHOFER);
        when(
            servicio.choferRepositorio.deEmpresa(USUARIO_ID, empresa.getId())
        ).thenReturn(Optional.empty());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.obtener(vehiculo.getId())
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void eliminarVehiculoBorraItvPncYArchivos() {
        InspeccionTecnicaVehicular itv = conId(
            new InspeccionTecnicaVehicular()
        );
        PermisoNacionalDeCirculacion pnc = conId(
            new PermisoNacionalDeCirculacion()
        );
        vehiculo.setInspeccionTecnicaVehicular(itv);
        vehiculo.setPermisoNacionalDeCirculacion(pnc);
        comoEncargado(true);

        servicio.eliminarVehiculo(vehiculo.getId());

        verify(servicio.servicioArchivos).eliminarTodos(itv);
        verify(servicio.itvRepositorio).delete(itv);
        verify(servicio.servicioArchivos).eliminarTodos(pnc);
        verify(servicio.pncRepositorio).delete(pnc);
        verify(servicio.vehiculoRepositorio).delete(vehiculo);
    }

    @Test
    void noSeEliminaUnVehiculoConGuias() {
        comoEncargado(true);
        when(
            servicio.vehiculoRepositorio.tieneGuias(vehiculo.getId())
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.eliminarVehiculo(vehiculo.getId())
        );
        assertEquals(CodigoError.VEHICULO_EN_USO, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).delete(any());
    }

    @Test
    void noSeEliminaUnVehiculoConInfracciones() {
        comoEncargado(true);
        when(
            servicio.vehiculoRepositorio.tieneInfracciones(vehiculo.getId())
        ).thenReturn(true);

        ConflictoException e = assertThrows(ConflictoException.class, () ->
            servicio.eliminarVehiculo(vehiculo.getId())
        );
        assertEquals(CodigoError.VEHICULO_EN_USO, e.codigo());
        verify(servicio.itvRepositorio, never()).delete(any());
        verify(servicio.vehiculoRepositorio, never()).delete(any());
    }

    @Test
    void soloElEncargadoDeLaEmpresaEliminaElVehiculo() {
        comoEncargado(false);

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.eliminarVehiculo(vehiculo.getId())
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).delete(any());
    }

    @Test
    void elAdministradorNoCreaVehiculosEnUnaEmpresaInexistente() {
        UUID empresaId = UUID.randomUUID();
        when(servicio.empresaRepositorio.findById(empresaId)).thenReturn(
            Optional.empty()
        );
        CrearVehiculoDto dto = new CrearVehiculoDto(
            "abc1234",
            "Volvo",
            "FH",
            BigDecimal.TEN,
            BigDecimal.ONE,
            empresaId
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.crearVehiculo(dto)
        );

        assertEquals(CodigoError.EMPRESA_NO_ENCONTRADA, e.codigo());
        verify(servicio.vehiculoRepositorio, never()).insert(any());
    }

    @Test
    void listarDevuelveLosResumenesDeTodosLosVehiculos() {
        vehiculo.setMatricula("ABC1234");
        PageRequest pedido = PageRequest.ofPage(1);
        when(servicio.vehiculoRepositorio.todos(eq(pedido), any())).thenReturn(
            new PageRecord<>(pedido, List.of(vehiculo), 1)
        );

        Page<ResumenVehiculoDto> pagina = servicio.listar(pedido, List.of());

        assertEquals(1, pagina.totalElements());
        ResumenVehiculoDto resumen = pagina.content().get(0);
        assertEquals(vehiculo.getId(), resumen.id());
        assertEquals("ABC1234", resumen.matricula());
        assertEquals(empresa.getId(), resumen.empresaId());
    }

    @Test
    void listarPorEmpresaBuscaPorMatricula() {
        PageRequest pedido = PageRequest.ofPage(1);
        when(
            servicio.vehiculoRepositorio.porEmpresa(
                eq(empresa.getId()),
                eq("%abc%"),
                eq(pedido),
                any()
            )
        ).thenReturn(new PageRecord<>(pedido, List.of(vehiculo), 1));

        Page<ResumenVehiculoDto> pagina = servicio.listarPorEmpresa(
            empresa.getId(),
            " ABC ",
            pedido,
            List.of()
        );

        verify(servicio.accesoEmpresa).exigirAcceso(empresa.getId());
        assertEquals(vehiculo.getId(), pagina.content().get(0).id());
    }

    @Test
    void eliminarUnVehiculoSinItvNiPncSoloBorraElVehiculo() {
        comoEncargado(true);

        servicio.eliminarVehiculo(vehiculo.getId());

        verifyNoInteractions(servicio.servicioArchivos);
        verify(servicio.itvRepositorio, never()).delete(any());
        verify(servicio.pncRepositorio, never()).delete(any());
        verify(servicio.vehiculoRepositorio).delete(vehiculo);
    }

    @Test
    void elAdministradorModificaVehiculosDeCualquierEmpresa() {
        when(
            servicio.vehiculoRepositorio.existeMatriculaEnOtro(
                "XYZ9876",
                vehiculo.getId()
            )
        ).thenReturn(false);

        DetalleVehiculoDto detalle = servicio.modificarVehiculo(
            vehiculo.getId(),
            modificacion()
        );

        assertEquals("XYZ9876", detalle.matricula());
        verify(servicio.accesoEmpresa, never()).esEncargadoDe(any());
    }

    @Test
    void reemplazaLaItvExistente() {
        comoEncargado(true);
        archivoSubidoDeTipo("application/pdf");
        InspeccionTecnicaVehicular existente = conId(
            new InspeccionTecnicaVehicular()
        );
        existente.setVehiculo(vehiculo);
        vehiculo.setInspeccionTecnicaVehicular(existente);

        DetalleItvDto detalle = servicio.reemplazarItv(
            vehiculo.getId(),
            DATOS_ITV,
            SUBIDO
        );

        assertEquals(existente.getId(), detalle.id());
        assertEquals(LocalDate.of(2027, 12, 31), detalle.fechaVencimiento());
        verify(servicio.itvRepositorio).update(existente);
        verify(servicio.itvRepositorio, never()).insert(any());
    }

    @Test
    void laAutoridadVeCualquierVehiculo() {
        comoRol(Roles.AUTORIDAD);

        assertEquals(vehiculo.getId(), servicio.obtener(vehiculo.getId()).id());
        verify(servicio.accesoEmpresa, never()).esEncargadoDe(any());
    }

    @Test
    void lasGuiasConAsignacionesRepetidasUsanLaPrimera() {
        Guia guia = conId(new Guia());
        guia.setEmpresa(empresa);
        guia.setVehiculo(vehiculo);
        guia.setFecha(LocalDate.of(2026, 10, 21));
        guia.setEstado(EstadoGuia.PENDIENTE);
        when(
            servicio.guiaRepositorio.deVehiculo(
                vehiculo.getId(),
                EstadoGuia.TODAS
            )
        ).thenReturn(List.of(guia));
        when(servicio.guiaRepositorio.asignaciones(any())).thenReturn(
            List.of(
                new AsignacionGuia(guia.getId(), "ABC1234", "Ana", "Perez"),
                new AsignacionGuia(guia.getId(), "XYZ9876", "Juan", "Gomez")
            )
        );

        DetalleVehiculoDto detalle = servicio.obtener(vehiculo.getId());

        assertEquals("Ana", detalle.guias().get(0).choferNombre());
    }

    private static Archivo archivo(String nombre) {
        Archivo archivo = conId(new Archivo());
        archivo.setNombre(nombre);
        return archivo;
    }

    private CrearVehiculoDto creacion() {
        return new CrearVehiculoDto(
            " abc1234 ",
            "Volvo",
            "FH",
            BigDecimal.TEN,
            BigDecimal.ONE,
            empresa.getId()
        );
    }

    private static ModificarVehiculoDto modificacion() {
        return new ModificarVehiculoDto(
            "xyz9876",
            "Scania",
            "R450",
            BigDecimal.TEN,
            BigDecimal.ONE
        );
    }

    @Test
    void pesajesDevuelveLosDeLaMatriculaEnElRango() {
        vehiculo.setMatricula("ABC1234");
        when(servicio.vehiculoRepositorio.porMatricula("ABC1234")).thenReturn(
            Optional.of(vehiculo)
        );
        Instant instante = Instant.parse("2026-03-02T12:00:00Z");
        when(
            servicio.balanzas.pesajesDe(
                "ABC1234",
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 3, 31)
            )
        ).thenReturn(
            new ConsultaPesajes(
                List.of(
                    new Pesaje(
                        "ABC1234",
                        instante,
                        new BigDecimal("15000"),
                        "norte"
                    )
                ),
                List.of("sur")
            )
        );

        PesajesVehiculoDto r = servicio.pesajes(
            filtroPesajes(" abc1234 ", "2026-03-01", "2026-03-31")
        );

        assertEquals(vehiculo.getId(), r.vehiculoId());
        assertEquals("ABC1234", r.matricula());
        assertEquals(
            List.of(
                new PesajeVehiculoDto(
                    instante,
                    new BigDecimal("15000"),
                    "norte"
                )
            ),
            r.pesajes()
        );
        assertEquals(List.of("sur"), r.nodosSinRespuesta());
    }

    @Test
    void pesajesAceptaUnSoloDia() {
        when(servicio.vehiculoRepositorio.porMatricula(any())).thenReturn(
            Optional.of(vehiculo)
        );
        when(servicio.balanzas.pesajesDe(any(), any(), any())).thenReturn(
            new ConsultaPesajes(List.of(), List.of())
        );

        servicio.pesajes(filtroPesajes("ABC1234", "2026-03-01", "2026-03-01"));

        verify(servicio.balanzas).pesajesDe(
            any(),
            eq(LocalDate.of(2026, 3, 1)),
            eq(LocalDate.of(2026, 3, 1))
        );
    }

    @Test
    void pesajesSinMatriculaFalla() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.pesajes(filtroPesajes(" ", "2026-03-01", "2026-03-31"))
        );
        assertEquals(CodigoError.MATRICULA_REQUERIDA, e.codigo());
        verifyNoInteractions(servicio.balanzas);
    }

    @Test
    void pesajesSinFechaFalla() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () -> servicio.pesajes(filtroPesajes("ABC1234", null, "2026-03-31"))
        );
        assertEquals(CodigoError.FECHA_INVALIDA, e.codigo());
    }

    @Test
    void pesajesConDesdePosteriorAHastaFalla() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.pesajes(
                    filtroPesajes("ABC1234", "2026-04-01", "2026-03-31")
                )
        );
        assertEquals(CodigoError.RANGO_FECHAS_INVALIDO, e.codigo());
    }

    @Test
    void pesajesConRangoDemasiadoLargoFalla() {
        ValidacionNegocioException e = assertThrows(
            ValidacionNegocioException.class,
            () ->
                servicio.pesajes(
                    filtroPesajes("ABC1234", "2025-01-01", "2026-03-31")
                )
        );
        assertEquals(CodigoError.RANGO_FECHAS_INVALIDO, e.codigo());
    }

    @Test
    void pesajesDeUnaMatriculaInexistenteFalla() {
        when(servicio.vehiculoRepositorio.porMatricula(any())).thenReturn(
            Optional.empty()
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.pesajes(
                    filtroPesajes("ABC1234", "2026-03-01", "2026-03-31")
                )
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
    }

    @Test
    void elEncargadoDeOtraEmpresaNoVeLosPesajes() {
        comoEncargado(false);
        when(servicio.vehiculoRepositorio.porMatricula(any())).thenReturn(
            Optional.of(vehiculo)
        );

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () ->
                servicio.pesajes(
                    filtroPesajes("ABC1234", "2026-03-01", "2026-03-31")
                )
        );
        assertEquals(CodigoError.VEHICULO_NO_ENCONTRADO, e.codigo());
        verifyNoInteractions(servicio.balanzas);
    }

    @Test
    void elEncargadoDeLaEmpresaVeLosPesajes() {
        comoEncargado(true);
        when(servicio.vehiculoRepositorio.porMatricula(any())).thenReturn(
            Optional.of(vehiculo)
        );
        when(servicio.balanzas.pesajesDe(any(), any(), any())).thenReturn(
            new ConsultaPesajes(List.of(), List.of())
        );

        assertEquals(
            List.of(),
            servicio
                .pesajes(filtroPesajes("ABC1234", "2026-03-01", "2026-03-31"))
                .pesajes()
        );
    }

    private static FiltroPesajesParams filtroPesajes(
        String matricula,
        String desde,
        String hasta
    ) {
        FiltroPesajesParams filtro = new FiltroPesajesParams();
        filtro.setMatricula(matricula);
        filtro.setDesde(desde);
        filtro.setHasta(hasta);
        return filtro;
    }

    /** El caller pasa a tener solo ese rol. */
    private void comoRol(String rol) {
        when(servicio.contexto.isCallerInRole(anyString())).thenAnswer(i ->
            rol.equals(i.getArgument(0))
        );
    }

    private void comoEncargado(boolean gestiona) {
        comoRol(Roles.ENCARGADO_EMPRESA);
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
