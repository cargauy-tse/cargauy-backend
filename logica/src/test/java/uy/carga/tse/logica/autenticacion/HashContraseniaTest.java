package uy.carga.tse.logica.autenticacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.security.enterprise.identitystore.Pbkdf2PasswordHash;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HashContraseniaTest {

    private final HashContrasenia hash = new HashContrasenia();

    @BeforeEach
    void preparar() {
        hash.pbkdf2 = mock(Pbkdf2PasswordHash.class);
        when(hash.pbkdf2.generate(any())).thenReturn("hash-ficticio");
        hash.iniciar();
    }

    @Test
    @SuppressWarnings("unchecked")
    void configuraPbkdf2ConLosParametrosRecomendados() {
        ArgumentCaptor<Map<String, String>> parametros =
            ArgumentCaptor.forClass(Map.class);
        verify(hash.pbkdf2).initialize(parametros.capture());

        assertEquals(
            "PBKDF2WithHmacSHA256",
            parametros.getValue().get("Pbkdf2PasswordHash.Algorithm")
        );
        assertTrue(
            Integer.parseInt(
                parametros.getValue().get("Pbkdf2PasswordHash.Iterations")
            ) >= 210000
        );
        assertEquals(
            "32",
            parametros.getValue().get("Pbkdf2PasswordHash.SaltSizeBytes")
        );
        assertEquals(
            "32",
            parametros.getValue().get("Pbkdf2PasswordHash.KeySizeBytes")
        );
    }

    @Test
    void hashearDelegaEnPbkdf2() {
        when(hash.pbkdf2.generate(aryEq("secreta".toCharArray()))).thenReturn(
            "hash-de-secreta"
        );

        assertEquals("hash-de-secreta", hash.hashear("secreta".toCharArray()));
    }

    @Test
    void verificarContraElHashAlmacenado() {
        when(
            hash.pbkdf2.verify(aryEq("secreta".toCharArray()), eq("almacenado"))
        ).thenReturn(true);

        assertTrue(hash.verificar("secreta".toCharArray(), "almacenado"));
        assertFalse(hash.verificar("otra".toCharArray(), "almacenado"));
    }

    @Test
    void sinHashAlmacenadoVerificaContraElFicticioYFalla() {
        // Aunque el ficticio coincidiera, sin hash no se puede entrar
        when(hash.pbkdf2.verify(any(), anyString())).thenReturn(true);

        assertFalse(hash.verificar("secreta".toCharArray(), null));

        verify(hash.pbkdf2).verify(
            aryEq("secreta".toCharArray()),
            eq("hash-ficticio")
        );
    }

    @Test
    void elHashFicticioSeGeneraUnaSolaVezAlIniciar() {
        hash.verificar("a".toCharArray(), null);
        hash.verificar("b".toCharArray(), null);

        // Solo la llamada de iniciar(): no se paga el costo de generarlo en
        // cada login fallido
        verify(hash.pbkdf2, times(1)).generate(any());
        verify(hash.pbkdf2).initialize(anyMap());
    }
}
