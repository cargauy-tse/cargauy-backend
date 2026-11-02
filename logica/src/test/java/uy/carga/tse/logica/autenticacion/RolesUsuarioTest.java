package uy.carga.tse.logica.autenticacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import uy.carga.tse.entidades.Administrador;
import uy.carga.tse.entidades.Autoridad;
import uy.carga.tse.entidades.Chofer;
import uy.carga.tse.entidades.EncargadoEmpresa;
import uy.carga.tse.entidades.Funcionario;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.usuario.AdministradorRepositorio;
import uy.carga.tse.logica.usuario.AutoridadRepositorio;
import uy.carga.tse.logica.usuario.ChoferRepositorio;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;
import uy.carga.tse.logica.usuario.FuncionarioRepositorio;

class RolesUsuarioTest {

    private final RolesUsuario roles = new RolesUsuario();
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void preparar() {
        roles.administradorRepositorio = mock(AdministradorRepositorio.class);
        roles.autoridadRepositorio = mock(AutoridadRepositorio.class);
        roles.choferRepositorio = mock(ChoferRepositorio.class);
        roles.encargadoEmpresaRepositorio = mock(
            EncargadoEmpresaRepositorio.class
        );
        roles.funcionarioRepositorio = mock(FuncionarioRepositorio.class);
        when(roles.administradorRepositorio.porUsuario(any())).thenReturn(
            Optional.empty()
        );
        when(roles.autoridadRepositorio.porUsuario(any())).thenReturn(
            Optional.empty()
        );
        when(roles.choferRepositorio.porUsuario(any())).thenReturn(
            Optional.empty()
        );
        when(roles.encargadoEmpresaRepositorio.porUsuario(any())).thenReturn(
            Optional.empty()
        );
        when(roles.funcionarioRepositorio.porUsuario(any())).thenReturn(
            Optional.empty()
        );
        when(
            roles.administradorRepositorio.usuariosConRol(anyCollection())
        ).thenReturn(List.of());
        when(
            roles.autoridadRepositorio.usuariosConRol(anyCollection())
        ).thenReturn(List.of());
        when(
            roles.choferRepositorio.usuariosConRol(anyCollection())
        ).thenReturn(List.of());
        when(
            roles.encargadoEmpresaRepositorio.usuariosConRol(anyCollection())
        ).thenReturn(List.of());
        when(
            roles.funcionarioRepositorio.usuariosConRol(anyCollection())
        ).thenReturn(List.of());
    }

    @ParameterizedTest
    @EnumSource(Rol.class)
    void cadaRolSeBuscaEnSuRepositorio(Rol rol) {
        switch (rol) {
            case ADMINISTRADOR -> when(
                roles.administradorRepositorio.porUsuario(usuario)
            ).thenReturn(Optional.of(new Administrador()));
            case AUTORIDAD -> when(
                roles.autoridadRepositorio.porUsuario(usuario)
            ).thenReturn(Optional.of(new Autoridad()));
            case CHOFER -> when(
                roles.choferRepositorio.porUsuario(usuario)
            ).thenReturn(Optional.of(new Chofer()));
            case ENCARGADO_EMPRESA -> when(
                roles.encargadoEmpresaRepositorio.porUsuario(usuario)
            ).thenReturn(Optional.of(new EncargadoEmpresa()));
            case FUNCIONARIO -> when(
                roles.funcionarioRepositorio.porUsuario(usuario)
            ).thenReturn(Optional.of(new Funcionario()));
        }

        assertEquals(EnumSet.of(rol), roles.de(usuario));
        for (Rol otro : Rol.values()) {
            assertEquals(otro == rol, roles.tiene(usuario, otro), otro.name());
        }
    }

    @Test
    void usuarioSinRolesTieneConjuntoVacio() {
        assertTrue(roles.de(usuario).isEmpty());
    }

    @Test
    void rolesDeVariosUsuariosConUnaConsultaPorRol() {
        UUID ana = UUID.randomUUID();
        UUID beto = UUID.randomUUID();
        UUID carla = UUID.randomUUID();
        List<UUID> ids = List.of(ana, beto, carla);
        when(roles.choferRepositorio.usuariosConRol(ids)).thenReturn(
            List.of(ana, beto)
        );
        when(roles.encargadoEmpresaRepositorio.usuariosConRol(ids)).thenReturn(
            List.of(beto)
        );
        when(roles.administradorRepositorio.usuariosConRol(ids)).thenReturn(
            List.of(ana)
        );

        Map<UUID, Set<Rol>> porUsuario = roles.de(ids);

        assertEquals(
            Map.of(
                ana,
                EnumSet.of(Rol.ADMINISTRADOR, Rol.CHOFER),
                beto,
                EnumSet.of(Rol.CHOFER, Rol.ENCARGADO_EMPRESA),
                carla,
                EnumSet.noneOf(Rol.class)
            ),
            porUsuario
        );
    }

    @Test
    void rolesDeNingunUsuarioNoConsulta() {
        assertTrue(roles.de(List.<UUID>of()).isEmpty());

        verifyNoInteractions(
            roles.administradorRepositorio,
            roles.autoridadRepositorio,
            roles.choferRepositorio,
            roles.encargadoEmpresaRepositorio,
            roles.funcionarioRepositorio
        );
    }

    @Test
    void reuneLosRolesDeCadaRepositorio() {
        when(roles.choferRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(new Chofer())
        );
        when(roles.funcionarioRepositorio.porUsuario(usuario)).thenReturn(
            Optional.of(new Funcionario())
        );

        assertEquals(
            EnumSet.of(Rol.CHOFER, Rol.FUNCIONARIO),
            roles.de(usuario)
        );
        assertTrue(roles.tiene(usuario, Rol.CHOFER));
        assertFalse(roles.tiene(usuario, Rol.ADMINISTRADOR));
    }

    @Test
    void sinRolesNoPuedeElegir() {
        assertThrows(UsuarioSinRolesException.class, () ->
            RolesUsuario.elegir(Set.of(), null)
        );
        assertThrows(UsuarioSinRolesException.class, () ->
            RolesUsuario.elegir(Set.of(), Rol.CHOFER)
        );
    }

    @Test
    void conUnSoloRolNoHaceFaltaPedirlo() {
        assertEquals(Rol.CHOFER, RolesUsuario.elegir(Set.of(Rol.CHOFER), null));
    }

    @Test
    void conVariosRolesHayQuePedirUno() {
        Set<Rol> habilitados = EnumSet.of(Rol.CHOFER, Rol.FUNCIONARIO);
        assertThrows(RolRequeridoException.class, () ->
            RolesUsuario.elegir(habilitados, null)
        );
        assertEquals(
            Rol.FUNCIONARIO,
            RolesUsuario.elegir(habilitados, Rol.FUNCIONARIO)
        );
    }

    @Test
    void noSePuedePedirUnRolQueNoTiene() {
        assertThrows(RolNoAsignadoException.class, () ->
            RolesUsuario.elegir(Set.of(Rol.CHOFER), Rol.ADMINISTRADOR)
        );
    }

    @Test
    void parseaElRolSinImportarMayusculasNiEspacios() {
        assertEquals(
            Rol.ENCARGADO_EMPRESA,
            RolesUsuario.parsear(" encargado_empresa ")
        );
        assertNull(RolesUsuario.parsear(null));
        assertNull(RolesUsuario.parsear("  "));
        assertThrows(RolInvalidoException.class, () ->
            RolesUsuario.parsear("JEFE")
        );
    }
}
