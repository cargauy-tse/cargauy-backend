package uy.carga.tse.servicios.recursos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.data.Sort;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.paginacion.PaginaDto;
import uy.carga.tse.datatypes.usuario.AgregarCiudadanoDto;
import uy.carga.tse.datatypes.usuario.AgregarFuncionarioDto;
import uy.carga.tse.datatypes.usuario.AsignarRolDto;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.EstadoUsuario;
import uy.carga.tse.datatypes.usuario.FiltroUsuarioParams;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.RolInvalidoException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal;
import uy.carga.tse.servicios.JaxRsFalso;

class UsuarioResourceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID EMPRESA = UUID.randomUUID();

    private final UsuarioResource recurso = new UsuarioResource();
    private DetalleUsuarioDto usuario;

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        recurso.usuarioServicio = mock(UsuarioServicioLocal.class);
        recurso.uriInfo = Recursos.uriInfo("/usuarios/ciudadanos");
        usuario = mock(DetalleUsuarioDto.class);
        when(usuario.id()).thenReturn(ID);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private void esCreado(Response r) {
        assertEquals(201, r.getStatus());
        // siempre /usuarios/{id}, aunque el alta sea en una subruta
        assertEquals(
            URI.create(Recursos.BASE + "/usuarios/" + ID),
            r.getLocation()
        );
        assertSame(usuario, r.getEntity());
    }

    @Test
    void listarParseaElRolDelFiltroYElOrden() {
        FiltroUsuarioParams filtro = new FiltroUsuarioParams();
        filtro.setSearch("ana");
        filtro.setEstado(EstadoUsuario.ACTIVO);
        filtro.setRol(" chofer ");
        ResumenUsuarioDto resumen = mock(ResumenUsuarioDto.class);
        when(
            recurso.usuarioServicio.listar(
                eq("ana"),
                eq(EstadoUsuario.ACTIVO),
                eq(Rol.CHOFER),
                any(),
                eq(List.of(Sort.asc("apellido")))
            )
        ).thenReturn(Recursos.pagina(List.of(resumen)));

        PaginaDto<ResumenUsuarioDto> pagina = recurso.listar(
            Recursos.params("apellido"),
            filtro
        );

        assertEquals(List.of(resumen), pagina.contenido());
    }

    @Test
    void listarSinRolNoFiltraPorRol() {
        when(
            recurso.usuarioServicio.listar(
                isNull(),
                isNull(),
                isNull(),
                any(),
                eq(List.of())
            )
        ).thenReturn(Recursos.pagina(List.of()));

        assertEquals(
            0,
            recurso
                .listar(Recursos.params(), new FiltroUsuarioParams())
                .totalElementos()
        );
    }

    @Test
    void listarConUnRolInexistenteEs400() {
        FiltroUsuarioParams filtro = new FiltroUsuarioParams();
        filtro.setRol("ROOT");

        assertThrows(RolInvalidoException.class, () ->
            recurso.listar(Recursos.params(), filtro)
        );
        verifyNoInteractions(recurso.usuarioServicio);
    }

    @Test
    void listarNoOrdenaPorCamposNoPermitidos() {
        assertThrows(BadRequestException.class, () ->
            recurso.listar(
                Recursos.params("contrasenia"),
                new FiltroUsuarioParams()
            )
        );
    }

    @Test
    void lasAltasResponden201ConLaUbicacionDelUsuario() {
        CrearUsuarioDto crear = mock(CrearUsuarioDto.class);
        when(recurso.usuarioServicio.crearUsuarioInterno(crear)).thenReturn(
            usuario
        );
        when(recurso.usuarioServicio.agregarFuncionario("123")).thenReturn(
            usuario
        );

        esCreado(recurso.crearUsuarioInterno(crear));
        esCreado(recurso.agregarFuncionario(new AgregarFuncionarioDto("123")));
    }

    @Test
    void agregarCiudadanoComoChofer() {
        when(recurso.usuarioServicio.agregarChofer("123", EMPRESA)).thenReturn(
            usuario
        );

        esCreado(
            recurso.agregarCiudadano(
                new AgregarCiudadanoDto(" chofer ", "123", EMPRESA)
            )
        );
    }

    @Test
    void agregarCiudadanoComoEncargado() {
        when(
            recurso.usuarioServicio.agregarEncargado("123", EMPRESA)
        ).thenReturn(usuario);

        esCreado(
            recurso.agregarCiudadano(
                new AgregarCiudadanoDto("ENCARGADO_EMPRESA", "123", EMPRESA)
            )
        );
    }

    @Test
    void agregarCiudadanoNoAceptaRolesInternos() {
        for (String rol : List.of("FUNCIONARIO", "ADMINISTRADOR", "otro")) {
            ValidacionNegocioException e = assertThrows(
                ValidacionNegocioException.class,
                () ->
                    recurso.agregarCiudadano(
                        new AgregarCiudadanoDto(rol, "123", EMPRESA)
                    )
            );
            assertEquals(CodigoError.ROL_INVALIDO, e.codigo());
        }
        verifyNoInteractions(recurso.usuarioServicio);
    }

    @Test
    void lasDemasOperacionesDelegan() {
        AsignarRolDto asignar = mock(AsignarRolDto.class);
        ModificarUsuarioDto modificar = mock(ModificarUsuarioDto.class);
        when(recurso.usuarioServicio.obtener(ID)).thenReturn(usuario);
        when(recurso.usuarioServicio.asignarRol(ID, asignar)).thenReturn(
            usuario
        );
        when(
            recurso.usuarioServicio.modificarUsuario(ID, modificar)
        ).thenReturn(usuario);
        when(recurso.usuarioServicio.darDeBaja(ID)).thenReturn(usuario);
        when(recurso.usuarioServicio.darDeAlta(ID)).thenReturn(usuario);

        assertSame(usuario, recurso.obtener(ID));
        assertSame(usuario, recurso.asignarRol(ID, asignar));
        assertSame(usuario, recurso.modificar(ID, modificar));
        assertSame(usuario, recurso.darDeBaja(ID));
        assertSame(usuario, recurso.darDeAlta(ID));
    }
}
