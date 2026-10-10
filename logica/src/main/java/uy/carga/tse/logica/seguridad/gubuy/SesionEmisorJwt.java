package uy.carga.tse.logica.seguridad.gubuy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.EnumSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.api.UsuarioGubUyServicioLocal;
import uy.carga.tse.logica.api.UsuarioGubUyServicioLocal.Cuenta;
import uy.carga.tse.logica.api.UsuarioGubUyServicioLocal.NuevoUsuario;
import uy.carga.tse.logica.excepciones.ConflictoException;
import uy.carga.tse.logica.seguridad.ServicioJwt;

/**
 * Caso de uso 3.4.7: busca al usuario por cedula; si es su primera
 * autenticacion obtiene sus datos de la PDI, verifica la mayoria de edad y lo
 * registra; elige el rol activo y emite el JWT con {@link ServicioJwt}.
 */
@ApplicationScoped
public class SesionEmisorJwt implements SesionEmisor {

    private static final Logger log = LoggerFactory.getLogger(
        SesionEmisorJwt.class
    );

    static final int EDAD_MINIMA = 18;

    /**
     * Roles que pueden entrar con gub.uy. Administrador y Autoridad usan el
     * mecanismo interno y nunca deben recibir un token por esta via, aunque el
     * usuario los tenga asignados.
     */
    static final Set<Rol> ROLES_GUBUY = EnumSet.of(
        Rol.CHOFER,
        Rol.ENCARGADO_EMPRESA,
        Rol.FUNCIONARIO
    );

    private final ServicioJwt jwt;
    private final UsuarioGubUyServicioLocal usuarios;
    private final PersonasPdi pdi;
    private final Clock reloj;

    /** Requerido por CDI para crear el proxy del bean. */
    protected SesionEmisorJwt() {
        this.jwt = null;
        this.usuarios = null;
        this.pdi = null;
        this.reloj = null;
    }

    @Inject
    public SesionEmisorJwt(
        ServicioJwt jwt,
        UsuarioGubUyServicioLocal usuarios,
        PersonasPdi pdi
    ) {
        this(jwt, usuarios, pdi, Clock.systemDefaultZone());
    }

    public SesionEmisorJwt(
        ServicioJwt jwt,
        UsuarioGubUyServicioLocal usuarios,
        PersonasPdi pdi,
        Clock reloj
    ) {
        this.jwt = jwt;
        this.usuarios = usuarios;
        this.pdi = pdi;
        this.reloj = reloj;
    }

    @Override
    public String emitirToken(GubUyIdentity identidad, Rol rolSolicitado) {
        if (rolSolicitado != null && !ROLES_GUBUY.contains(rolSolicitado)) {
            throw new GubUyAuthException(
                "rol_no_permitido",
                "Ese rol no inicia sesion con gub.uy"
            );
        }

        Cuenta cuenta = usuarios
            .buscarPorCi(identidad.documento())
            .orElseGet(() -> registrarNuevo(identidad));

        Set<Rol> habilitados = EnumSet.noneOf(Rol.class);
        cuenta
            .roles()
            .stream()
            .filter(ROLES_GUBUY::contains)
            .forEach(habilitados::add);

        Rol activo = elegirRol(habilitados, rolSolicitado);
        return jwt.emitir(cuenta.id(), activo).token();
    }

    private Cuenta registrarNuevo(GubUyIdentity identidad) {
        String ci = identidad.documento();
        if (identidad.email() == null || identidad.email().isBlank()) {
            throw new GubUyAuthException(
                "email_requerido",
                "gub.uy no informo un correo electronico"
            );
        }
        PersonasPdi.DatosPersona persona = pdi
            .obtener(ci)
            .orElseThrow(() ->
                new GubUyAuthException(
                    "persona_no_encontrada",
                    "No se pudieron obtener los datos de la persona"
                )
            );
        int edad = Period.between(
            persona.fechaNacimiento(),
            LocalDate.now(reloj)
        ).getYears();
        if (edad < EDAD_MINIMA) {
            log.info("Primera autenticacion rechazada: menor de edad");
            throw new GubUyAuthException(
                "menor_de_edad",
                "Solo pueden ingresar personas mayores de edad"
            );
        }
        try {
            return usuarios.registrar(
                new NuevoUsuario(
                    ci,
                    persona.nombre(),
                    persona.apellido(),
                    identidad.email(),
                    persona.fechaNacimiento()
                )
            );
        } catch (ConflictoException e) {
            // O bien dos primeros logins del mismo usuario corrieron a la vez
            // (el otro ya lo registro), o el correo lo usa otro usuario.
            return usuarios
                .buscarPorCi(ci)
                .orElseThrow(() ->
                    new GubUyAuthException(
                        "email_en_uso",
                        "Ya existe un usuario con ese correo electronico",
                        e
                    )
                );
        }
    }

    private static Rol elegirRol(Set<Rol> habilitados, Rol solicitado) {
        if (habilitados.isEmpty()) {
            throw new GubUyAuthException(
                "sin_rol",
                "El usuario no tiene un rol asignado"
            );
        }
        if (solicitado != null) {
            if (!habilitados.contains(solicitado)) {
                throw new GubUyAuthException(
                    "sin_rol",
                    "El usuario no tiene el rol solicitado"
                );
            }
            return solicitado;
        }
        if (habilitados.size() == 1) {
            return habilitados.iterator().next();
        }
        throw new GubUyAuthException(
            "rol_requerido",
            "El usuario tiene varios roles: indicar con cual ingresar"
        );
    }
}
