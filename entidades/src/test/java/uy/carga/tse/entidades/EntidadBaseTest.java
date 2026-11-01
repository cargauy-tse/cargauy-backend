package uy.carga.tse.entidades;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EntidadBaseTest {

    private static final UUID ID = UUID.randomUUID();

    @Test
    void esIgualASiMisma() {
        Usuario usuario = new Usuario();

        assertEquals(usuario, usuario);
    }

    @Test
    void dosEntidadesDeLaMismaClaseConElMismoIdSonIguales() {
        assertEquals(usuario(ID), usuario(ID));
    }

    @Test
    void conDistintoIdNoSonIguales() {
        assertNotEquals(usuario(ID), usuario(UUID.randomUUID()));
    }

    @Test
    void sinIdSoloEsIgualASiMisma() {
        // Antes del persist dos entidades nuevas son distintas
        assertNotEquals(new Usuario(), new Usuario());
        assertNotEquals(new Usuario(), usuario(ID));
    }

    @Test
    void conElMismoIdPeroDeOtraClaseNoSonIguales() {
        Empresa empresa = new Empresa();
        empresa.setId(ID);

        assertNotEquals(usuario(ID), empresa);
    }

    @Test
    void noEsIgualAAlgoQueNoEsUnaEntidad() {
        assertFalse(usuario(ID).equals(ID));
        assertFalse(usuario(ID).equals(null));
    }

    @Test
    void elHashNoCambiaAlAsignarElId() {
        Usuario usuario = new Usuario();
        Set<Usuario> conjunto = new HashSet<>(Set.of(usuario));
        int antes = usuario.hashCode();

        usuario.setId(ID);

        assertEquals(antes, usuario.hashCode());
        assertTrue(conjunto.contains(usuario));
        assertEquals(usuario(ID).hashCode(), usuario.hashCode());
    }

    @Test
    void elTextoTieneLaClaseYElId() {
        assertEquals("Usuario#" + ID, usuario(ID).toString());
        assertEquals("Empresa#null", new Empresa().toString());
    }

    @Test
    void unUsuarioOUnaEmpresaEstanDeBajaSiTienenFechaDeBaja() {
        Usuario usuario = new Usuario();
        Empresa empresa = new Empresa();
        assertFalse(usuario.estaDeBaja());
        assertFalse(empresa.estaDeBaja());

        usuario.setFechaBaja(Instant.now());
        empresa.setFechaBaja(Instant.now());

        assertTrue(usuario.estaDeBaja());
        assertTrue(empresa.estaDeBaja());
    }

    private static Usuario usuario(UUID id) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        return usuario;
    }
}
