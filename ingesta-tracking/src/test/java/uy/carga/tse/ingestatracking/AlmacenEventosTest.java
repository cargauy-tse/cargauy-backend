package uy.carga.tse.ingestatracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mongodb.MongoBulkWriteException;
import com.mongodb.MongoTimeoutException;
import com.mongodb.ServerAddress;
import com.mongodb.bulk.BulkWriteError;
import com.mongodb.bulk.BulkWriteResult;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.InsertManyOptions;
import com.mongodb.client.result.InsertManyResult;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.BsonDocument;
import org.bson.BsonString;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AlmacenEventosTest {

    private static final EventoTracking EVENTO = new EventoTracking(
        "SBA1234",
        Instant.parse("2026-10-14T15:30:00Z"),
        -56.1645,
        -34.9011
    );
    private static final EventoTracking OTRO = new EventoTracking(
        "SBA1234",
        Instant.parse("2026-10-14T15:30:30Z"),
        -56.17,
        -34.9
    );

    @SuppressWarnings("unchecked")
    private final MongoCollection<Document> coleccion = mock(
        MongoCollection.class
    );

    private final AlmacenEventos almacen = new AlmacenEventos(coleccion);

    @BeforeEach
    void preparar() {
        InsertManyResult resultado = mock(InsertManyResult.class);
        when(resultado.getInsertedIds()).thenReturn(
            Map.of(0, new BsonString("a"), 1, new BsonString("b"))
        );
        when(coleccion.insertMany(anyList(), any())).thenReturn(resultado);
    }

    @Test
    void armaElDocumentoConElIdDeDeduplicacion() {
        Instant antes = Instant.now();
        Document documento = AlmacenEventos.documento(EVENTO);
        Instant despues = Instant.now();

        assertEquals("SBA1234_2026-10-14T15:30:00Z", documento.get("_id"));
        assertEquals("SBA1234", documento.get("matricula"));
        assertEquals(
            Date.from(Instant.parse("2026-10-14T15:30:00Z")),
            documento.get("timestamp")
        );
        assertEquals(
            new Document("type", "Point").append(
                "coordinates",
                List.of(-56.1645, -34.9011)
            ),
            documento.get("geom")
        );
        Instant recibidoEn = documento
            .get("recibidoEn", Date.class)
            .toInstant();
        assertFalse(recibidoEn.isBefore(antes));
        assertFalse(recibidoEn.isAfter(despues));
    }

    @Test
    void guardaElProveedorSoloSiVino() {
        assertFalse(AlmacenEventos.documento(EVENTO).containsKey("proveedor"));

        Document documento = AlmacenEventos.documento(
            new EventoTracking(
                "SBA1234",
                Instant.parse("2026-10-14T15:30:00Z"),
                -56.1645,
                -34.9011,
                "tracking-sur"
            )
        );

        assertEquals("tracking-sur", documento.get("proveedor"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void insertaElLoteSinOrden() {
        assertEquals(2, almacen.guardar(List.of(EVENTO, OTRO)));

        ArgumentCaptor<List<Document>> documentos = ArgumentCaptor.forClass(
            List.class
        );
        ArgumentCaptor<InsertManyOptions> opciones = ArgumentCaptor.forClass(
            InsertManyOptions.class
        );
        verify(coleccion).insertMany(documentos.capture(), opciones.capture());
        assertEquals(2, documentos.getValue().size());
        assertEquals(false, opciones.getValue().isOrdered());
    }

    @Test
    void noLlamaAMongoSiNoHayEventos() {
        assertEquals(0, almacen.guardar(List.of()));

        verifyNoInteractions(coleccion);
    }

    @Test
    void ignoraLosEventosQueYaEstaban() {
        MongoBulkWriteException error = errorDeEscritura(
            1,
            AlmacenEventos.CLAVE_DUPLICADA
        );
        when(coleccion.insertMany(anyList(), any())).thenThrow(error);

        assertEquals(1, almacen.guardar(List.of(EVENTO, OTRO)));
    }

    @Test
    void descartaLosEventosQueRechazaElValidator() {
        MongoBulkWriteException error = errorDeEscritura(
            1,
            AlmacenEventos.DOCUMENTO_INVALIDO
        );
        when(coleccion.insertMany(anyList(), any())).thenThrow(error);

        assertEquals(1, almacen.guardar(List.of(EVENTO, OTRO)));
    }

    @Test
    void propagaLosDemasErroresDeEscritura() {
        MongoBulkWriteException error = errorDeEscritura(0, 13);
        when(coleccion.insertMany(anyList(), any())).thenThrow(error);

        assertSame(
            error,
            assertThrows(MongoBulkWriteException.class, () ->
                almacen.guardar(List.of(EVENTO, OTRO))
            )
        );
    }

    @Test
    void propagaLaFaltaDeConexion() {
        when(coleccion.insertMany(anyList(), any())).thenThrow(
            new MongoTimeoutException("sin servidor")
        );

        assertThrows(MongoTimeoutException.class, () ->
            almacen.guardar(List.of(EVENTO))
        );
    }

    /** El primer evento se inserto y el segundo fallo con {@code codigo}. */
    private static MongoBulkWriteException errorDeEscritura(
        int insertados,
        int codigo
    ) {
        BulkWriteResult resultado = mock(BulkWriteResult.class);
        when(resultado.getInsertedCount()).thenReturn(insertados);
        return new MongoBulkWriteException(
            resultado,
            List.of(new BulkWriteError(codigo, "error", new BsonDocument(), 1)),
            null,
            new ServerAddress(),
            Set.of()
        );
    }
}
