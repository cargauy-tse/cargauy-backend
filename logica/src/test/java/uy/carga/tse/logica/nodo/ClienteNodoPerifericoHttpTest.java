package uy.carga.tse.logica.nodo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;

class ClienteNodoPerifericoHttpTest {

    @Test
    void interpretaLaRespuestaDelNodo() {
        RespuestaNodoPeriferico respuesta =
            ClienteNodoPerifericoHttp.interpretar(
                """
                {"nombre":"sur","estado":"ENCENDIDO","vehiculos":10,\
                "eventosEnviados":3,"ultimoEnvio":null,"ultimoError":null}"""
            );

        assertEquals("sur", respuesta.nombre());
        assertEquals(EstadoNodoPeriferico.ENCENDIDO, respuesta.estado());
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "no es json",
            "{}",
            "{\"nombre\":\"sur\"}",
            "{\"nombre\":\"sur\",\"estado\":\"ROTO\"}",
            "{\"nombre\":1,\"estado\":\"APAGADO\"}",
        }
    )
    void unaRespuestaIlegibleEsSinRespuesta(String cuerpo) {
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> ClienteNodoPerifericoHttp.interpretar(cuerpo)
        );

        assertEquals(CodigoError.NODO_PERIFERICO_SIN_RESPUESTA, e.codigo());
    }

    @Test
    void unNodoInalcanzableEsSinRespuesta() {
        ClienteNodoPerifericoHttp cliente = new ClienteNodoPerifericoHttp();
        cliente.iniciar(Map.of("NODOS_PERIFERICOS_TIMEOUT_MS", "500")::get);

        // Puerto 1: nadie escucha, la conexion se rechaza enseguida
        ServicioNoDisponibleException e = assertThrows(
            ServicioNoDisponibleException.class,
            () -> cliente.estado("http://127.0.0.1:1")
        );

        assertEquals(CodigoError.NODO_PERIFERICO_SIN_RESPUESTA, e.codigo());
    }

    @Test
    void leeLaConfiguracionConDefaults() {
        NodosPerifericosConfig config = NodosPerifericosConfig.fromLookup(
            Map.<String, String>of()::get
        );

        assertNull(config.token());
        assertEquals(Duration.ofMillis(3000), config.timeout());
    }

    @Test
    void unTimeoutInvalidoFallaAlDesplegar() {
        assertThrows(IllegalStateException.class, () ->
            NodosPerifericosConfig.fromLookup(
                Map.of("NODOS_PERIFERICOS_TIMEOUT_MS", "0")::get
            )
        );
    }

    @Test
    void aceptaLosNombresAnterioresDeLasVariables() {
        NodosPerifericosConfig config = NodosPerifericosConfig.fromLookup(
            Map.of(
                "NODOS_TRACKING_TOKEN",
                "viejo",
                "NODOS_TRACKING_TIMEOUT_MS",
                "1500"
            )::get
        );

        assertEquals("viejo", config.token());
        assertEquals(Duration.ofMillis(1500), config.timeout());
    }

    @Test
    void elNombreNuevoGanaAlAnterior() {
        NodosPerifericosConfig config = NodosPerifericosConfig.fromLookup(
            Map.of(
                "NODOS_PERIFERICOS_TOKEN",
                "nuevo",
                "NODOS_TRACKING_TOKEN",
                "viejo"
            )::get
        );

        assertEquals("nuevo", config.token());
    }

    @Test
    void interpretaLaRespuestaDeUnNodoDeBalanzas() {
        RespuestaNodoPeriferico respuesta =
            ClienteNodoPerifericoHttp.interpretar(
                """
                {"nombre":"este","estado":"APAGADO","pesajes":22,\
                "consultasAtendidas":3,"ultimaConsulta":null}"""
            );

        assertEquals("este", respuesta.nombre());
        assertEquals(EstadoNodoPeriferico.APAGADO, respuesta.estado());
    }
}
