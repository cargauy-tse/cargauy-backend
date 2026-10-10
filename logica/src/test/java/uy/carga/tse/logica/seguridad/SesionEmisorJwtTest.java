package uy.carga.tse.logica.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.api.UsuarioGubUyServicioLocal;
import uy.carga.tse.logica.excepciones.ConflictoException;
import uy.carga.tse.logica.seguridad.gubuy.GubUyAuthException;
import uy.carga.tse.logica.seguridad.gubuy.GubUyIdentity;
import uy.carga.tse.logica.seguridad.gubuy.GubUyUnavailableException;
import uy.carga.tse.logica.seguridad.gubuy.PersonasPdi;
import uy.carga.tse.logica.seguridad.gubuy.PersonasPdi.DatosPersona;
import uy.carga.tse.logica.seguridad.gubuy.SesionEmisorJwt;

/**
 * Esta en el paquete de ServicioJwt porque su inicializacion es de paquete.
 * Usa el ServicioJwt real y verifica los tokens que emite.
 */
class SesionEmisorJwtTest {

    private static final Clock RELOJ = Clock.fixed(
        Instant.parse("2026-10-09T12:00:00Z"),
        ZoneOffset.UTC
    );
    private static final LocalDate HOY = LocalDate.of(2026, 10, 9);
    private static final GubUyIdentity IDENTIDAD = new GubUyIdentity(
        "uid-1",
        "12345678",
        "persona@example.uy",
        "2"
    );

    /** Usuarios en memoria. */
    static class UsuariosFalsos implements UsuarioGubUyServicioLocal {

        final Map<String, Cuenta> porCi = new HashMap<>();
        final java.util.List<NuevoUsuario> registrados = new java.util.ArrayList<>();
        ConflictoException fallaAlRegistrar;
        Cuenta apareceTrasElConflicto;

        @Override
        public Optional<Cuenta> buscarPorCi(String ci) {
            return Optional.ofNullable(porCi.get(ci));
        }

        @Override
        public Cuenta registrar(NuevoUsuario datos) {
            if (fallaAlRegistrar != null) {
                if (apareceTrasElConflicto != null) {
                    porCi.put(datos.ci(), apareceTrasElConflicto);
                }
                throw fallaAlRegistrar;
            }
            registrados.add(datos);
            Cuenta cuenta = new Cuenta(UUID.randomUUID(), Set.of());
            porCi.put(datos.ci(), cuenta);
            return cuenta;
        }
    }

    private ServicioJwt jwt;
    private UsuariosFalsos usuarios;
    private Optional<DatosPersona> persona;
    private boolean pdiCaida;
    private int consultasPdi;
    private SesionEmisorJwt emisor;

    @BeforeEach
    void preparar() {
        jwt = new ServicioJwt();
        jwt.iniciar(
            Map.of("JWT_SECRET", "secreto-de-prueba-0123456789abcdefghij")::get
        );
        usuarios = new UsuariosFalsos();
        persona = Optional.of(
            new DatosPersona("Ana", "Perez", HOY.minusYears(30))
        );
        pdiCaida = false;
        consultasPdi = 0;
        PersonasPdi pdi = ci -> {
            consultasPdi++;
            if (pdiCaida) {
                throw new GubUyUnavailableException("PDI caida");
            }
            return persona;
        };
        emisor = new SesionEmisorJwt(jwt, usuarios, pdi, RELOJ);
    }

    private UUID alta(Rol... roles) {
        UUID id = UUID.randomUUID();
        usuarios.porCi.put(
            IDENTIDAD.documento(),
            new UsuarioGubUyServicioLocal.Cuenta(id, Set.of(roles))
        );
        return id;
    }

    private Identidad identidadDe(String token) {
        return jwt.verificar(token);
    }

    @Test
    void usuarioConUnSoloRolEntraSinIndicarlo() {
        UUID id = alta(Rol.CHOFER);
        Identidad identidad = identidadDe(emisor.emitirToken(IDENTIDAD, null));
        assertEquals(new Identidad(id, Rol.CHOFER), identidad);
        assertEquals(0, consultasPdi, "ya registrado: no se consulta la PDI");
    }

    @Test
    void conVariosRolesUsaElSolicitado() {
        UUID id = alta(Rol.CHOFER, Rol.ENCARGADO_EMPRESA);
        Identidad identidad = identidadDe(
            emisor.emitirToken(IDENTIDAD, Rol.ENCARGADO_EMPRESA)
        );
        assertEquals(new Identidad(id, Rol.ENCARGADO_EMPRESA), identidad);
    }

    @Test
    void conVariosRolesYSinIndicarCualEsAmbiguo() {
        alta(Rol.CHOFER, Rol.ENCARGADO_EMPRESA);
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals("rol_requerido", e.code());
    }

    @Test
    void rolSolicitadoQueNoTieneSeRechaza() {
        alta(Rol.CHOFER);
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, Rol.FUNCIONARIO)
        );
        assertEquals("sin_rol", e.code());
    }

    @Test
    void administradorYAutoridadNuncaEntranPorGubUyAunqueLosTenga() {
        alta(Rol.ADMINISTRADOR, Rol.AUTORIDAD);
        for (Rol rol : new Rol[] { Rol.ADMINISTRADOR, Rol.AUTORIDAD }) {
            GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
                emisor.emitirToken(IDENTIDAD, rol)
            );
            assertEquals("rol_no_permitido", e.code());
        }
        // sin pedir rol: sus roles internos no cuentan
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals("sin_rol", e.code());
    }

    @Test
    void administradorQueTambienEsChoferEntraSoloComoChofer() {
        UUID id = alta(Rol.ADMINISTRADOR, Rol.CHOFER);
        assertEquals(
            new Identidad(id, Rol.CHOFER),
            identidadDe(emisor.emitirToken(IDENTIDAD, null))
        );
    }

    @Test
    void primeraAutenticacionRegistraConLosDatosDeLaPdiPeroSinRolNoEntra() {
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, Rol.CHOFER)
        );
        assertEquals("sin_rol", e.code());

        assertEquals(1, usuarios.registrados.size());
        UsuarioGubUyServicioLocal.NuevoUsuario nuevo = usuarios.registrados.get(0);
        assertEquals("12345678", nuevo.ci());
        assertEquals("Ana", nuevo.nombre());
        assertEquals("Perez", nuevo.apellido());
        assertEquals("persona@example.uy", nuevo.email());
        assertEquals(HOY.minusYears(30), nuevo.fechaNacimiento());

        // la segunda vez ya existe: no se vuelve a registrar ni a consultar la PDI
        assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, Rol.CHOFER)
        );
        assertEquals(1, usuarios.registrados.size());
        assertEquals(1, consultasPdi);
    }

    @Test
    void menorDeEdadNoSeRegistra() {
        persona = Optional.of(
            new DatosPersona("Ana", "Perez", HOY.minusYears(18).plusDays(1))
        );
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals("menor_de_edad", e.code());
        assertEquals(0, usuarios.registrados.size());
    }

    @Test
    void conExactamenteDieciochoAniosSeRegistra() {
        persona = Optional.of(
            new DatosPersona("Ana", "Perez", HOY.minusYears(18))
        );
        assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        ); // sin_rol, pero quedo registrado
        assertEquals(1, usuarios.registrados.size());
    }

    @Test
    void siLaPdiNoConoceLaCedulaNoSeRegistra() {
        persona = Optional.empty();
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals("persona_no_encontrada", e.code());
        assertEquals(0, usuarios.registrados.size());
    }

    @Test
    void sinCorreoNoSeRegistraNiSeConsultaLaPdi() {
        GubUyIdentity sinCorreo = new GubUyIdentity("uid-1", "12345678", null, null);
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(sinCorreo, null)
        );
        assertEquals("email_requerido", e.code());
        assertEquals(0, consultasPdi);
    }

    @Test
    void siLaPdiNoResponde_elNuevoFallaConUnavailableYElExistenteEntra() {
        pdiCaida = true;
        assertThrows(GubUyUnavailableException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals(0, usuarios.registrados.size());

        UUID id = alta(Rol.FUNCIONARIO);
        assertEquals(
            new Identidad(id, Rol.FUNCIONARIO),
            identidadDe(emisor.emitirToken(IDENTIDAD, null))
        );
    }

    @Test
    void siDosPrimerosLoginsCorrenALaVezUsaElUsuarioQueCreoElOtro() {
        UUID id = UUID.randomUUID();
        usuarios.fallaAlRegistrar = new ConflictoException("ci repetida");
        usuarios.apareceTrasElConflicto =
            new UsuarioGubUyServicioLocal.Cuenta(id, Set.of(Rol.CHOFER));

        assertEquals(
            new Identidad(id, Rol.CHOFER),
            identidadDe(emisor.emitirToken(IDENTIDAD, null))
        );
    }

    @Test
    void siElConflictoEsPorCorreoDeOtroUsuarioSeInforma() {
        usuarios.fallaAlRegistrar = new ConflictoException("email repetido");
        GubUyAuthException e = assertThrows(GubUyAuthException.class, () ->
            emisor.emitirToken(IDENTIDAD, null)
        );
        assertEquals("email_en_uso", e.code());
    }
}
