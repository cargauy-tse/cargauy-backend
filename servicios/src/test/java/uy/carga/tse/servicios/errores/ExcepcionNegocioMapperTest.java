package uy.carga.tse.servicios.errores;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.CredencialesInvalidasException;
import uy.carga.tse.logica.autenticacion.RolNoAsignadoException;
import uy.carga.tse.logica.autenticacion.RolRequeridoException;
import uy.carga.tse.logica.autenticacion.TokenInvalidoException;
import uy.carga.tse.logica.autenticacion.gubuy.GubUyAuthException;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.ExcepcionNegocio;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.servicios.JaxRsFalso;

class ExcepcionNegocioMapperTest {

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    @Test
    void cadaCategoriaTieneSuEstado() {
        CodigoError c = CodigoError.DATOS_INVALIDOS;
        assertEquals(
            Status.BAD_REQUEST,
            ExcepcionNegocioMapper.estadoDe(
                new ValidacionNegocioException(c, "x")
            )
        );
        assertEquals(
            Status.FORBIDDEN,
            ExcepcionNegocioMapper.estadoDe(new AccesoDenegadoException(c, "x"))
        );
        assertEquals(
            Status.NOT_FOUND,
            ExcepcionNegocioMapper.estadoDe(
                new RecursoNoEncontradoException(c, "x")
            )
        );
        assertEquals(
            Status.CONFLICT,
            ExcepcionNegocioMapper.estadoDe(new ConflictoException(c, "x"))
        );
        assertEquals(
            Status.SERVICE_UNAVAILABLE,
            ExcepcionNegocioMapper.estadoDe(
                new ServicioNoDisponibleException(c, "x")
            )
        );
    }

    @Test
    void lasSubclasesHeredanElEstadoDeSuCategoria() {
        assertEquals(
            Status.UNAUTHORIZED,
            ExcepcionNegocioMapper.estadoDe(
                new CredencialesInvalidasException()
            )
        );
        assertEquals(
            Status.UNAUTHORIZED,
            ExcepcionNegocioMapper.estadoDe(new TokenInvalidoException("x"))
        );
        assertEquals(
            Status.UNAUTHORIZED,
            ExcepcionNegocioMapper.estadoDe(
                new GubUyAuthException(CodigoError.GUBUY_TOKEN_INVALIDO, "x")
            )
        );
        assertEquals(
            Status.BAD_REQUEST,
            ExcepcionNegocioMapper.estadoDe(
                new RolRequeridoException(List.of(Rol.CHOFER, Rol.FUNCIONARIO))
            )
        );
        assertEquals(
            Status.FORBIDDEN,
            ExcepcionNegocioMapper.estadoDe(
                new RolNoAsignadoException(Rol.CHOFER)
            )
        );
    }

    @Test
    void laRespuestaLlevaElEstadoElCodigoYElMensajeEnJson() {
        JaxRsFalso.instalar();

        Response r = new ExcepcionNegocioMapper().toResponse(
            new ConflictoException(
                CodigoError.DATOS_INVALIDOS,
                "La matricula ya existe"
            )
        );

        assertEquals(409, r.getStatus());
        assertEquals(
            MediaType.APPLICATION_JSON,
            r.getHeaderString(HttpHeaders.CONTENT_TYPE)
        );
        assertEquals(
            new ErrorDto(
                409,
                CodigoError.DATOS_INVALIDOS,
                "La matricula ya existe"
            ),
            r.getEntity()
        );
    }

    @Test
    void elDetalleDeUnServicioExternoCaidoNoLlegaAlCliente() {
        JaxRsFalso.instalar();

        Response r = new ExcepcionNegocioMapper().toResponse(
            new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "GET http://balanzas.interno:8080/api devolvio 502"
            )
        );

        assertEquals(503, r.getStatus());
        assertEquals(
            "El servicio no esta disponible en este momento",
            ((ErrorDto) r.getEntity()).mensaje()
        );
        assertEquals(
            CodigoError.BALANZAS_NO_DISPONIBLE,
            ((ErrorDto) r.getEntity()).codigo()
        );
    }

    @Test
    void unRechazoDeAutenticacionConservaSuCodigoYMensaje() {
        JaxRsFalso.instalar();

        Response r = new ExcepcionNegocioMapper().toResponse(
            new GubUyAuthException(CodigoError.GUBUY_TOKEN_INVALIDO, "firma")
        );

        assertEquals(
            new ErrorDto(401, CodigoError.GUBUY_TOKEN_INVALIDO, "firma"),
            r.getEntity()
        );
    }

    @Test
    void unaExcepcionDeNegocioSinCategoriaDa500() {
        ExcepcionNegocio sinCategoria = new ExcepcionNegocio(
            CodigoError.DATOS_INVALIDOS,
            "x"
        ) {};

        assertEquals(
            Status.INTERNAL_SERVER_ERROR,
            ExcepcionNegocioMapper.estadoDe(sinCategoria)
        );
    }
}
