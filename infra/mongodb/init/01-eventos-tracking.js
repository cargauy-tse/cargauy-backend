db.createCollection("eventos_tracking", {
  validator: {
    $jsonSchema: {
      bsonType: "object",
      required: ["matricula", "timestamp", "geom"],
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
        }
      }
    }
  }
});

db.eventos_tracking.createIndex({ matricula: 1, timestamp: 1 });
