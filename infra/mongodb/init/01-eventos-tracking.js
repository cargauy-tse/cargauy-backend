db.createCollection("eventos_tracking", {
  validator: {
    $jsonSchema: {
      bsonType: "object",
      required: ["matricula", "timestamp", "geom", "recibidoEn"],
      properties: {
        matricula: { bsonType: "string" },
        timestamp: { bsonType: "date" },
        // GeoJSON Point en WGS84 (SRID 4326): coordinates es [longitud, latitud]
        geom: {
          bsonType: "object",
          required: ["type", "coordinates"],
          properties: {
            type: { enum: ["Point"] },
            coordinates: {
              bsonType: "array",
              minItems: 2,
              maxItems: 2,
              items: { bsonType: "double" }
            }
          }
        },
        // Momento en que el evento se guardo en Mongo (no su timestamp propio):
        // lo usa AuditoriaTrackingJob para delimitar la ventana de cada corrida
        recibidoEn: { bsonType: "date" },
        // Nombre del nodo de tracking que publico el evento (opcional)
        proveedor: { bsonType: "string" }
      }
    }
  }
});

db.eventos_tracking.createIndex({ matricula: 1, timestamp: 1 });
db.eventos_tracking.createIndex({ recibidoEn: 1 });
// Ultima actividad de cada nodo de tracking (campo opcional proveedor). Lo
// crea tambien ingesta-tracking al arrancar, para las bases ya existentes
db.eventos_tracking.createIndex(
  { proveedor: 1, recibidoEn: -1 },
  { name: "proveedor_recibidoEn" }
);
