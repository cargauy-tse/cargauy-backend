package uy.carga.tse.servicios.errores;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.security.Principal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.servicios.JaxRsFalso;

class ForbiddenMapperTest {

    private final ForbiddenMapper mapper = new ForbiddenMapper();

    @BeforeEach
    void preparar() {
        JaxRsFalso.instalar();
        mapper.securityContext = mock(SecurityContext.class);
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void sinUsuarioAutenticadoDa401ConDesafioBearer() {
        Response r = mapper.toResponse(new ForbiddenException());

        assertEquals(401, r.getStatus());
        assertEquals("Bearer", r.getHeaderString("WWW-Authenticate"));
        assertEquals(
            new ErrorDto(401, CodigoError.NO_AUTENTICADO, "No autenticado"),
            r.getEntity()
        );
    }

    @Test
    void conUsuarioSinElRolDa403SinDesafio() {
        when(mapper.securityContext.getUserPrincipal()).thenReturn(
            mock(Principal.class)
        );

        Response r = mapper.toResponse(new ForbiddenException());

        assertEquals(403, r.getStatus());
        assertNull(r.getHeaderString("WWW-Authenticate"));
        assertEquals(
            CodigoError.OPERACION_NO_PERMITIDA,
            ((ErrorDto) r.getEntity()).codigo()
        );
    }
}
