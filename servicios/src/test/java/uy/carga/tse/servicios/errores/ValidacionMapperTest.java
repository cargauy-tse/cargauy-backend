package uy.carga.tse.servicios.errores;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.RuntimeDelegate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.error.ErrorDto;
import uy.carga.tse.servicios.JaxRsFalso;

class ValidacionMapperTest {

    private final ValidacionMapper mapper = new ValidacionMapper();

    @BeforeEach
    void instalarJaxRs() {
        JaxRsFalso.instalar();
    }

    @AfterEach
    void restaurar() {
        RuntimeDelegate.setInstance(null);
    }

    private static ConstraintViolation<?> violacion(
        String campo,
        String mensaje
    ) {
        Path ruta = mock(Path.class);
        when(ruta.toString()).thenReturn(campo);
        ConstraintViolation<?> v = mock(ConstraintViolation.class);
        when(v.getPropertyPath()).thenReturn(ruta);
        when(v.getMessage()).thenReturn(mensaje);
        return v;
    }

    @Test
    void da400ConUnDetalleOrdenadoPorCadaViolacion() {
        Response r = mapper.toResponse(
            new ConstraintViolationException(
                Set.of(
                    violacion("crear.dto.nombre", "no debe estar vacio"),
                    violacion("crear.dto.ci", "no debe estar vacio"),
                    violacion("crear.params.size", "debe ser menor a 100")
                )
            )
        );

        assertEquals(400, r.getStatus());
        assertEquals(
            new ErrorDto(
                400,
                CodigoError.DATOS_INVALIDOS,
                "Datos invalidos",
                List.of(
                    "crear.dto.ci: no debe estar vacio",
                    "crear.dto.nombre: no debe estar vacio",
                    "crear.params.size: debe ser menor a 100"
                )
            ),
            r.getEntity()
        );
    }

    @Test
    void sinViolacionesIgualDa400ConLaListaVacia() {
        Response r = mapper.toResponse(
            new ConstraintViolationException(Set.of())
        );

        assertEquals(400, r.getStatus());
        assertEquals(List.of(), ((ErrorDto) r.getEntity()).detalles());
    }
}
