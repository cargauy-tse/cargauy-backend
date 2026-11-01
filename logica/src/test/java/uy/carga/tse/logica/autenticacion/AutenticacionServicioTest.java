package uy.carga.tse.logica.autenticacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.IniciarSesionDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.AutenticacionServicioLocal.Cuenta;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.usuario.UsuarioMapperImpl;
import uy.carga.tse.logica.usuario.UsuarioRepositorio;

class AutenticacionServicioTest {

    private static final Instant VENCE = Instant.parse("2026-10-13T12:30:00Z");
    private static final String HASH = "hash-de-secreta";

    private final AutenticacionServicio servicio = new AutenticacionServicio();
    private final Usuario usuario = conId(new Usuario());

    @BeforeEach
    void preparar() {
        servicio.usuarioRepositorio = mock(UsuarioRepositorio.class);
        servicio.usuarioMapper = new UsuarioMapperImpl();
        servicio.roles = mock(RolesUsuario.class);
        servicio.hashContrasenia = mock(HashContrasenia.class);
        servicio.servicioJwt = mock(ServicioJwt.class);

        usuario.setCi("12345678");
        usuario.setNombre("Ana");
        usuario.setApellido("Perez");
        usuario.setContrasenia(HASH);
        when(servicio.usuarioRepositorio.porCi("12345678")).thenReturn(
            Optional.of(usuario)
        );
        when(servicio.usuarioRepositorio.findById(usuario.getId())).thenReturn(
            Optional.of(usuario)
        );
        when(
            servicio.hashContrasenia.verificar(
                aryEq("secreta".toCharArray()),
                eq(HASH)
            )
        ).thenReturn(true);
        when(servicio.roles.de(usuario)).thenReturn(EnumSet.of(Rol.CHOFER));
        when(servicio.servicioJwt.emitir(any(), any())).thenAnswer(i ->
            new Sesion("token", VENCE, i.getArgument(1))
        );
    }

    private static IniciarSesionDto login(String ci, String clave, String rol) {
        return new IniciarSesionDto(ci, clave, rol);
    }

    @Test
    void iniciarSesionEmiteElTokenConElUnicoRol() {
        DetalleSesionDto sesion = servicio.iniciarSesion(
            login("12345678", "secreta", null)
        );

        verify(servicio.servicioJwt).emitir(usuario.getId(), Rol.CHOFER);
        assertEquals("token", sesion.token());
        assertEquals("CHOFER", sesion.rol());
        assertEquals(VENCE, sesion.expiraEn());
        assertEquals("12345678", sesion.ci());
    }

    @Test
    void iniciarSesionNormalizaLaCedula() {
        DetalleSesionDto sesion = servicio.iniciarSesion(
            login(" 1.234.567-8 ", "secreta", null)
        );

        assertEquals("token", sesion.token());
    }

    @Test
    void iniciarSesionConElRolPedido() {
        when(servicio.roles.de(usuario)).thenReturn(
            EnumSet.of(Rol.CHOFER, Rol.FUNCIONARIO)
        );

        DetalleSesionDto sesion = servicio.iniciarSesion(
            login("12345678", "secreta", "funcionario")
        );

        verify(servicio.servicioJwt).emitir(usuario.getId(), Rol.FUNCIONARIO);
        assertEquals("FUNCIONARIO", sesion.rol());
    }

    @Test
    void contraseniaIncorrectaSonCredencialesInvalidas() {
        CredencialesInvalidasException e = assertThrows(
            CredencialesInvalidasException.class,
            () -> servicio.iniciarSesion(login("12345678", "otra", null))
        );

        assertEquals(CodigoError.CREDENCIALES_INVALIDAS, e.codigo());
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void cedulaNoRegistradaVerificaIgualLaContrasenia() {
        assertThrows(CredencialesInvalidasException.class, () ->
            servicio.iniciarSesion(login("87654321", "secreta", null))
        );

        // Para que el tiempo de respuesta no revele si la ci existe
        verify(servicio.hashContrasenia).verificar(
            aryEq("secreta".toCharArray()),
            isNull()
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void usuarioSinContraseniaNoPuedeEntrarConContrasenia() {
        // Usuarios que solo entran por gub.uy
        usuario.setContrasenia(null);

        assertThrows(CredencialesInvalidasException.class, () ->
            servicio.iniciarSesion(login("12345678", "secreta", null))
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void usuarioDadoDeBajaConContraseniaCorrectaNoEntra() {
        usuario.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));

        AccesoDenegadoException e = assertThrows(
            AccesoDenegadoException.class,
            () -> servicio.iniciarSesion(login("12345678", "secreta", null))
        );

        assertEquals(CodigoError.USUARIO_DADO_DE_BAJA, e.codigo());
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void usuarioDadoDeBajaConContraseniaIncorrectaNoRevelaLaBaja() {
        usuario.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));

        assertThrows(CredencialesInvalidasException.class, () ->
            servicio.iniciarSesion(login("12345678", "otra", null))
        );
    }

    @Test
    void rolInvalidoSeRechaza() {
        assertThrows(RolInvalidoException.class, () ->
            servicio.iniciarSesion(login("12345678", "secreta", "JEFE"))
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void conVariosRolesHayQuePedirUno() {
        when(servicio.roles.de(usuario)).thenReturn(
            EnumSet.of(Rol.CHOFER, Rol.FUNCIONARIO)
        );

        assertThrows(RolRequeridoException.class, () ->
            servicio.iniciarSesion(login("12345678", "secreta", null))
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void noSePuedeEntrarConUnRolNoAsignado() {
        assertThrows(RolNoAsignadoException.class, () ->
            servicio.iniciarSesion(
                login("12345678", "secreta", "ADMINISTRADOR")
            )
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void usuarioSinRolesNoPuedeEntrar() {
        when(servicio.roles.de(usuario)).thenReturn(EnumSet.noneOf(Rol.class));

        assertThrows(UsuarioSinRolesException.class, () ->
            servicio.iniciarSesion(login("12345678", "secreta", null))
        );
        verify(servicio.servicioJwt, never()).emitir(any(), any());
    }

    @Test
    void detalleSesionDevuelveLosDatosDelUsuarioSinToken() {
        DetalleSesionDto detalle = servicio.detalleSesion(
            usuario.getId(),
            Rol.ADMINISTRADOR,
            VENCE
        );

        assertNull(detalle.token());
        assertEquals("ADMINISTRADOR", detalle.rol());
        assertEquals(VENCE, detalle.expiraEn());
        assertEquals("12345678", detalle.ci());
        assertEquals("Ana", detalle.nombre());
        assertEquals("Perez", detalle.apellido());
    }

    @Test
    void detalleSesionDeUnUsuarioInexistenteEsRolRevocado() {
        UUID id = UUID.randomUUID();
        when(servicio.usuarioRepositorio.findById(id)).thenReturn(
            Optional.empty()
        );

        assertThrows(RolRevocadoException.class, () ->
            servicio.detalleSesion(id, Rol.ADMINISTRADOR, VENCE)
        );
    }

    @Test
    void cuentaPorCiDevuelveElIdYLosRoles() {
        Cuenta cuenta = servicio.cuentaPorCi("1.234.567-8").orElseThrow();

        assertEquals(usuario.getId(), cuenta.id());
        assertEquals(Set.of(Rol.CHOFER), cuenta.roles());
    }

    @Test
    void cuentaPorCiDeUnaCedulaNoRegistradaEsVacia() {
        assertTrue(servicio.cuentaPorCi("87654321").isEmpty());
    }

    @Test
    void cuentaPorCiDeUnUsuarioDadoDeBajaSeRechaza() {
        usuario.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));

        AccesoDenegadoException e = assertThrows(
            AccesoDenegadoException.class,
            () -> servicio.cuentaPorCi("12345678")
        );
        assertEquals(CodigoError.USUARIO_DADO_DE_BAJA, e.codigo());
    }

    @Test
    void exigirRolPasaSiElUsuarioActivoTieneElRol() {
        when(servicio.roles.tiene(usuario, Rol.CHOFER)).thenReturn(true);

        servicio.exigirRol(usuario.getId(), Rol.CHOFER);
    }

    @Test
    void exigirRolDeUnRolQuitadoEsRolRevocado() {
        when(servicio.roles.tiene(usuario, Rol.CHOFER)).thenReturn(false);

        RolRevocadoException e = assertThrows(RolRevocadoException.class, () ->
            servicio.exigirRol(usuario.getId(), Rol.CHOFER)
        );
        assertEquals(CodigoError.ROL_REVOCADO, e.codigo());
    }

    @Test
    void exigirRolDeUnUsuarioDadoDeBajaEsRolRevocado() {
        usuario.setFechaBaja(Instant.parse("2026-01-01T00:00:00Z"));
        when(servicio.roles.tiene(usuario, Rol.CHOFER)).thenReturn(true);

        assertThrows(RolRevocadoException.class, () ->
            servicio.exigirRol(usuario.getId(), Rol.CHOFER)
        );
    }

    @Test
    void exigirRolDeUnUsuarioInexistenteEsRolRevocado() {
        UUID id = UUID.randomUUID();
        when(servicio.usuarioRepositorio.findById(id)).thenReturn(
            Optional.empty()
        );

        assertThrows(RolRevocadoException.class, () ->
            servicio.exigirRol(id, Rol.CHOFER)
        );
    }
}
