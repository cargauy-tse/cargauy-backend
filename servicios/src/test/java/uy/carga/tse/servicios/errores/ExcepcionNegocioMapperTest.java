package uy.carga.tse.servicios.errores;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.ws.rs.core.Response.Status;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.excepciones.ConflictoException;
import uy.carga.tse.logica.excepciones.CredencialesInvalidasException;
import uy.carga.tse.logica.excepciones.EmpresaAjenaException;
import uy.carga.tse.logica.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.excepciones.RolRequeridoException;
import uy.carga.tse.logica.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.excepciones.TokenInvalidoException;
import uy.carga.tse.logica.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.seguridad.gubuy.GubUyAuthException;

/**
 * Solo el estado: armar la Response necesita la implementacion de JAX-RS,
 * que la da el servidor.
 */
class ExcepcionNegocioMapperTest {

    @Test
    void cadaCategoriaTieneSuEstado() {
        CodigoError c = CodigoError.DATOS_INVALIDOS;
        assertEquals(
            Status.BAD_REQUEST,
            ExcepcionNegocioMapper.estadoDe(new ValidacionNegocioException(c, "x"))
        );
        assertEquals(
            Status.FORBIDDEN,
            ExcepcionNegocioMapper.estadoDe(new AccesoDenegadoException(c, "x"))
        );
        assertEquals(
            Status.NOT_FOUND,
            ExcepcionNegocioMapper.estadoDe(new RecursoNoEncontradoException(c, "x"))
        );
        assertEquals(
            Status.CONFLICT,
            ExcepcionNegocioMapper.estadoDe(new ConflictoException(c, "x"))
        );
        assertEquals(
            Status.SERVICE_UNAVAILABLE,
            ExcepcionNegocioMapper.estadoDe(new ServicioNoDisponibleException(c, "x"))
        );
    }

    @Test
    void lasSubclasesHeredanElEstadoDeSuCategoria() {
        assertEquals(
            Status.UNAUTHORIZED,
            ExcepcionNegocioMapper.estadoDe(new CredencialesInvalidasException())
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
            ExcepcionNegocioMapper.estadoDe(new EmpresaAjenaException(UUID.randomUUID()))
        );
    }
}
