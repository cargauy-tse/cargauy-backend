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
        recibidoEn: { bsonType: "date" }
      }
    }
  }
});

db.eventos_tracking.createIndex({ matricula: 1, timestamp: 1 });
db.eventos_tracking.createIndex({ recibidoEn: 1 });
