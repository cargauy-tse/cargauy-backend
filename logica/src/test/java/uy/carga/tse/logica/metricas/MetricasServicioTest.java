package uy.carga.tse.logica.metricas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mongodb.MongoTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.metricas.EstadoInstancia;
import uy.carga.tse.datatypes.metricas.InstanciaMetricasDto;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;
import uy.carga.tse.datatypes.metricas.MetricasDto;
import uy.carga.tse.logica.metricas.MetricasIngestaRepositorio.FotoIngesta;

class MetricasServicioTest {

    private static final Instant AHORA = Instant.parse("2026-11-01T14:03:15Z");

    private final MetricasServicio servicio = new MetricasServicio();

    @BeforeEach
    void preparar() {
        servicio.registro = new RegistroMetricas();
        servicio.registro.iniciar(variable ->
            variable.equals("HOSTNAME") ? "logica-1" : null
        );
        servicio.ingestaRepositorio = mock(MetricasIngestaRepositorio.class);
        servicio.reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
    }

    private static FotoIngesta tomadaHace(long segundos) {
        return new FotoIngesta(
            "ingesta-1",
            AHORA.minusSeconds(3600),
            AHORA.minusSeconds(segundos),
            Map.of()
        );
    }

    @Test
    void devuelveLasDeLaLogicaEnMemoria() {
        servicio.registro.medicion(RegistroMetricas.API).procesado(1_000_000);

        MetricasDto metricas = servicio.obtener();

        assertEquals(AHORA, metricas.generado());
        assertEquals("logica-1", metricas.logica().instancia());
        assertEquals(EstadoInstancia.UP, metricas.logica().estado());
        assertEquals(
            1,
            metricas
                .logica()
                .mediciones()
                .get(RegistroMetricas.API)
                .procesados()
        );
    }

    @Test
    void laIngestaConFotoRecienteEstaUp() {
        when(servicio.ingestaRepositorio.todas()).thenReturn(
            List.of(tomadaHace(15))
        );

        List<InstanciaMetricasDto> ingesta = servicio.obtener().ingesta();

        assertEquals(1, ingesta.size());
        assertEquals("ingesta-1", ingesta.getFirst().instancia());
        assertEquals(EstadoInstancia.UP, ingesta.getFirst().estado());
    }

    @Test
    void laIngestaConFotoViejaEstaStale() {
        when(servicio.ingestaRepositorio.todas()).thenReturn(
            List.of(tomadaHace(MetricasServicio.VIGENCIA.toSeconds()))
        );

        assertEquals(
            EstadoInstancia.STALE,
            servicio.obtener().ingesta().getFirst().estado()
        );
    }

    @Test
    void siNoSePuedeLeerMongoDevuelveIgualLasDeLaLogica() {
        when(servicio.ingestaRepositorio.todas()).thenThrow(
            new MongoTimeoutException("sin servidor")
        );

        MetricasDto metricas = servicio.obtener();

        assertNull(metricas.ingesta());
        assertEquals("logica-1", metricas.logica().instancia());
    }

    @Test
    void elRepositorioLeeElDocumentoQuePublicaLaIngesta() {
        Medicion medicion = new Medicion();
        medicion.procesados(10, 5_000_000);
        medicion.lag(3L);
        MedicionDto foto = medicion.foto();
        Document documento = new Document("_id", "ingesta-1")
            .append("inicio", Date.from(AHORA.minusSeconds(60)))
            .append("tomadaEn", Date.from(AHORA))
            .append(
                "mediciones",
                new Document("tracking", new Document(Medicion.aMapa(foto)))
            );

        FotoIngesta leida = MetricasIngestaRepositorio.aFoto(documento);

        assertEquals("ingesta-1", leida.instancia());
        assertEquals(AHORA.minusSeconds(60), leida.inicio());
        assertEquals(AHORA, leida.tomadaEn());
        assertEquals(Map.of("tracking", foto), leida.mediciones());
    }

    @Test
    void elRegistroDevuelveLaMismaMedicionPorComponente() {
        RegistroMetricas registro = new RegistroMetricas();

        assertEquals(registro.medicion("a"), registro.medicion("a"));
        registro.medicion("b");
        assertEquals(List.of("a", "b"), List.copyOf(registro.fotos().keySet()));
    }
}
