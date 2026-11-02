package uy.carga.tse.servicios.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.security.enterprise.credential.UsernamePasswordCredential;
import jakarta.security.enterprise.identitystore.CredentialValidationResult;
import jakarta.security.enterprise.identitystore.IdentityStore.ValidationType;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.AutenticacionServicioLocal;
import uy.carga.tse.logica.autenticacion.Identidad;
import uy.carga.tse.logica.autenticacion.RolRevocadoException;
import uy.carga.tse.logica.autenticacion.ServicioJwt;
import uy.carga.tse.logica.autenticacion.TokenInvalidoException;

class IdentityStoreJwtTest {

    private final IdentityStoreJwt store = new IdentityStoreJwt();
    private final UUID usuarioId = UUID.randomUUID();

    @BeforeEach
    void preparar() {
        store.servicioJwt = mock(ServicioJwt.class);
        store.autenticacionServicio = mock(AutenticacionServicioLocal.class);
        when(store.servicioJwt.verificar("valido")).thenReturn(
            new Identidad(usuarioId, Rol.CHOFER)
        );
    }

    @Test
    void validaYDaLosGrupos() {
        // Sin PROVIDE_GROUPS el contenedor descarta el rol
        assertEquals(
            Set.of(ValidationType.VALIDATE, ValidationType.PROVIDE_GROUPS),
            store.validationTypes()
        );
    }

    @Test
    void unTokenValidoDeUnRolVigenteAutenticaConElRolComoGrupo() {
        CredentialValidationResult resultado = store.validate(
            new CredencialJwt("valido")
        );

        assertEquals(
            CredentialValidationResult.Status.VALID,
            resultado.getStatus()
        );
        assertEquals(
            usuarioId.toString(),
            resultado.getCallerPrincipal().getName()
        );
        assertEquals(Set.of("CHOFER"), resultado.getCallerGroups());
        verify(store.autenticacionServicio).exigirRol(usuarioId, Rol.CHOFER);
    }

    @Test
    void unTokenInvalidoNoAutentica() {
        when(store.servicioJwt.verificar("falso")).thenThrow(
            new TokenInvalidoException("firma")
        );

        CredentialValidationResult resultado = store.validate(
            new CredencialJwt("falso")
        );

        assertSame(CredentialValidationResult.INVALID_RESULT, resultado);
        verify(store.autenticacionServicio, never()).exigirRol(any(), any());
    }

    @Test
    void unRolRevocadoNoAutenticaAunqueElTokenSeaValido() {
        doThrow(new RolRevocadoException(usuarioId, Rol.CHOFER))
            .when(store.autenticacionServicio)
            .exigirRol(usuarioId, Rol.CHOFER);

        CredentialValidationResult resultado = store.validate(
            new CredencialJwt("valido")
        );

        assertSame(CredentialValidationResult.INVALID_RESULT, resultado);
    }

    @Test
    void otrasCredencialesNoLasValida() {
        CredentialValidationResult resultado = store.validate(
            new UsernamePasswordCredential("ana", "secreta")
        );

        assertSame(CredentialValidationResult.NOT_VALIDATED_RESULT, resultado);
        verifyNoInteractions(store.servicioJwt, store.autenticacionServicio);
    }

    @Test
    void laCredencialNoMuestraElTokenEnLosLogs() {
        assertEquals(
            "CredencialJwt[]",
            new CredencialJwt("secreto").toString()
        );
    }
}
