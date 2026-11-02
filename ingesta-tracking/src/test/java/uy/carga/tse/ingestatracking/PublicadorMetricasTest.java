package uy.carga.tse.ingestatracking;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.MongoTimeoutException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Map;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uy.carga.tse.datatypes.metricas.Medicion;
import uy.carga.tse.datatypes.metricas.MedicionDto;

class PublicadorMetricasTest {

    private static final Instant AHORA = Instant.parse("2026-11-01T14:03:15Z");

    private final PublicadorMetricas publicador = new PublicadorMetricas();

    @SuppressWarnings("unchecked")
    private final MongoCollection<Document> coleccion = mock(
        MongoCollection.class
    );

    @BeforeEach
    void preparar() {
        publicador.coleccion = coleccion;
        publicador.instancia = "ingesta-1";
        publicador.consumidor = new ConsumidorTracking();
        publicador.reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
        publicador.inicio = AHORA.minusSeconds(60);
    }

    @Test
    void elDocumentoTieneLaInstanciaLasFechasYLasMediciones() {
        Medicion medicion = new Medicion();
        medicion.procesados(3, 2_000_000);
        MedicionDto foto = medicion.foto();
        Instant inicio = AHORA.minusSeconds(3600);

        Document documento = PublicadorMetricas.documento(
            "ingesta-1",
            inicio,
            AHORA,
            Map.of("tracking", foto)
        );

        assertEquals("ingesta-1", documento.get("_id"));
        assertEquals(Date.from(inicio), documento.get("inicio"));
        assertEquals(Date.from(AHORA), documento.get("tomadaEn"));
        Document tracking = documento
            .get("mediciones", Document.class)
            .get("tracking", Document.class);
        assertEquals(foto, Medicion.desdeMapa(tracking));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pisaElDocumentoDeLaInstanciaConUpsert() {
        publicador.publicar();

        ArgumentCaptor<Bson> filtro = ArgumentCaptor.forClass(Bson.class);
        ArgumentCaptor<Document> documento = ArgumentCaptor.forClass(
            Document.class
        );
        ArgumentCaptor<ReplaceOptions> opciones = ArgumentCaptor.forClass(
            ReplaceOptions.class
        );
        verify(coleccion).replaceOne(
            filtro.capture(),
            documento.capture(),
            opciones.capture()
        );
        assertEquals(
            Filters.eq("_id", "ingesta-1").toBsonDocument(),
            filtro.getValue().toBsonDocument()
        );
        assertEquals(Date.from(AHORA), documento.getValue().get("tomadaEn"));
        assertTrue(
            documento
                .getValue()
                .get("mediciones", Document.class)
                .containsKey(PublicadorMetricas.COMPONENTE)
        );
        assertTrue(opciones.getValue().isUpsert());
    }

    @Test
    @SuppressWarnings("unchecked")
    void siMongoNoRespondeNoLanza() {
        when(
            coleccion.replaceOne(
                any(Bson.class),
                any(Document.class),
                any(ReplaceOptions.class)
            )
        ).thenThrow(new MongoTimeoutException("sin servidor"));

        assertDoesNotThrow(publicador::publicar);
    }

    @Test
    void laInstanciaEsElHostnameSiEstaDefinido() {
        assertEquals(
            "wildfly-ingesta-1",
            PublicadorMetricas.nombreInstancia(variable ->
                variable.equals("HOSTNAME") ? " wildfly-ingesta-1 " : null
            )
        );
    }

    @Test
    void sinHostnameUsaOtroNombreNoVacio() {
        assertTrue(
            !PublicadorMetricas.nombreInstancia(variable -> null).isBlank()
        );
    }

    @Test
    void exigeMongoUriConBase() {
        assertThrows(IllegalStateException.class, () ->
            publicador.iniciar(variable -> null)
        );
        assertThrows(IllegalStateException.class, () ->
            publicador.iniciar(variable ->
                variable.equals("MONGO_URI")
                    ? "mongodb://localhost:27017"
                    : null
            )
        );
    }
}
