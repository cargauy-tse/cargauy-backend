package uy.carga.tse.servicios.errores;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ServiceUnavailableException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.servicios.JaxRsFalso;

class ExcepcionGenericaMapperTest {

    private final ExcepcionGenericaMapper mapper =
        new ExcepcionGenericaMapper();

    @BeforeEach
    void instalarJaxRs() {
        JaxRsFalso.instalar();
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void unErrorDelClienteDeJaxRsConservaSuEstado() {
        Response r = mapper.toResponse(
            new BadRequestException("Campo de ordenamiento no permitido: x")
        );

        assertEquals(400, r.getStatus());
        assertEquals(
            new ErrorDto(
                400,
                CodigoError.SOLICITUD_INVALIDA,
                "Campo de ordenamiento no permitido: x"
            ),
            r.getEntity()
        );
        assertEquals(
            MediaType.APPLICATION_JSON,
            r.getHeaderString(HttpHeaders.CONTENT_TYPE)
        );
    }

    @Test
    void unaRutaInexistenteNoEsUnErrorInterno() {
        assertEquals(
            404,
            mapper.toResponse(new NotFoundException("no existe")).getStatus()
        );
    }

    /**
     * RFC 9110: un 405 debe decir en Allow que metodos acepta el recurso. El
     * mapper rearma la respuesta y se pierden los encabezados de la original.
     */
    @Test
    void unMetodoNoPermitidoConservaElEncabezadoAllow() {
        Response original = Response.status(405)
            .header(HttpHeaders.ALLOW, "GET")
            .build();

        Response r = mapper.toResponse(new NotAllowedException(original));

        assertEquals(405, r.getStatus());
        assertEquals("GET", r.getHeaderString(HttpHeaders.ALLOW));
    }

    @Test
    void unErrorDelServidorDeJaxRsEsUnErrorInterno() {
        Response r = mapper.toResponse(new ServiceUnavailableException());

        assertEquals(500, r.getStatus());
        assertEquals(
            CodigoError.ERROR_INTERNO,
            ((ErrorDto) r.getEntity()).codigo()
        );
    }

    @Test
    void cualquierOtraExcepcionDa500SinFiltrarElDetalle() {
        Response r = mapper.toResponse(
            new IllegalStateException("password=secreto en jdbc:postgresql")
        );

        assertEquals(500, r.getStatus());
        assertEquals(
            new ErrorDto(
                500,
                CodigoError.ERROR_INTERNO,
                "Error interno del servidor"
            ),
            r.getEntity()
        );
    }
}
