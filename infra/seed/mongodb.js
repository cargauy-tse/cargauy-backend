// Eventos de tracking de desarrollo (los corre seed.sh contra
// cargauy_tracking). Un punto cada 5 minutos a lo largo de cada recorrido,
// entre el inicio y el fin del viaje que registro postgis.sql: los horarios
// tienen que coincidir con los de ese archivo. En los viajes con guia el
// vehiculo queda parado durante la carga, la descarga y los incidentes que lo
// detienen, en el mismo lugar que la ubicacion del evento de postgis.sql.
//
// Los documentos llevan seed: true. Cada corrida borra los suyos y los vuelve
// a generar, asi no se acumulan si se corre otro dia (las fechas son relativas
// a hoy).

// Montevideo es UTC-3 todo el anio (sin horario de verano desde 2015)
const DESFASE_MONTEVIDEO_HORAS = 3;
const INTERVALO_MINUTOS = 5;

const hoyMontevideo = new Date(
  Date.now() - DESFASE_MONTEVIDEO_HORAS * 3600 * 1000
);

/** Instante de la hora local de Montevideo de hoy + dias. */
function ts(dias, hora) {
  const [h, m] = hora.split(":").map(Number);
  return new Date(
    Date.UTC(
      hoyMontevideo.getUTCFullYear(),
      hoyMontevideo.getUTCMonth(),
      hoyMontevideo.getUTCDate() + dias,
      h + DESFASE_MONTEVIDEO_HORAS,
      m
    )
  );
}

/**
 * Puntos cada INTERVALO_MINUTOS entre desde y hasta (inclusive), repartidos a
 * velocidad constante sobre el recorrido. recorrido: [longitud, latitud] de
 * las localidades por las que pasa.
 */
function puntos(matricula, recorrido, desde, hasta) {
  // Un solo punto: el vehiculo esta parado
  if (recorrido.length === 1) {
    recorrido = [recorrido[0], recorrido[0]];
  }
  const tramos = [];
  let total = 0;
  for (let i = 1; i < recorrido.length; i++) {
    const [x0, y0] = recorrido[i - 1];
    const [x1, y1] = recorrido[i];
    const largo = Math.hypot(x1 - x0, y1 - y0);
    tramos.push({ desde: recorrido[i - 1], hasta: recorrido[i], largo });
    total += largo;
  }

  const paso = INTERVALO_MINUTOS * 60 * 1000;
  const cantidad = Math.round((hasta - desde) / paso);
  const documentos = [];
  for (let n = 0; n <= cantidad; n++) {
    let avance = (total * n) / cantidad;
    let tramo = tramos[0];
    for (tramo of tramos) {
      // El ultimo tramo se queda con lo que sobre por redondeo
      if (avance <= tramo.largo || tramo === tramos[tramos.length - 1]) {
        break;
      }
      avance -= tramo.largo;
    }
    const f = tramo.largo === 0 ? 0 : Math.min(avance / tramo.largo, 1);
    const longitud = tramo.desde[0] + (tramo.hasta[0] - tramo.desde[0]) * f;
    const latitud = tramo.desde[1] + (tramo.hasta[1] - tramo.desde[1]) * f;
    const timestamp = new Date(desde.getTime() + n * paso);
    documentos.push({
      // Mismo formato que EventoTracking.id() (Instant.toString())
      _id: matricula + "_" + timestamp.toISOString().replace(".000Z", "Z"),
      matricula,
      timestamp,
      geom: {
        type: "Point",
        coordinates: [
          Math.round(longitud * 1e6) / 1e6,
          Math.round(latitud * 1e6) / 1e6
        ]
      },
      // Como si hubieran llegado en el momento: la auditoria de tracking ya
      // los dejo atras
      recibidoEn: timestamp,
      seed: true
    });
  }
  return documentos;
}

/**
 * Puntos de un viaje. Con etapas ({ hasta, recorrido }, una detras de otra
 * desde v.desde) cada una tiene su propio horario; el primer punto de cada
 * etapa es el ultimo de la anterior y no se repite.
 */
function puntosViaje(v) {
  if (!v.etapas) {
    return puntos(v.matricula, v.recorrido, v.desde, v.hasta);
  }
  let desde = v.desde;
  return v.etapas.flatMap((etapa, i) => {
    const documentos = puntos(v.matricula, etapa.recorrido, desde, etapa.hasta);
    desde = etapa.hasta;
    return i === 0 ? documentos : documentos.slice(1);
  });
}

const MONTEVIDEO_PUERTO = [-56.2105, -34.8941];
const MONTEVIDEO_TRES_CRUCES = [-56.1645, -34.8695];
const SANTIAGO_VAZQUEZ = [-56.3509, -34.7902];
const SALTO = [-57.9612, -31.388];
const PAYSANDU = [-58.0756, -32.3214];
const DURAZNO = [-56.5236, -33.3806];
const RIVERA = [-55.5507, -30.9053];
const EMPALME_RUTA_22 = [-57.234, -34.3683];
const COLONIA = [-57.84, -34.4626];
const LIBERTAD = [-56.6195, -34.6331];
const MERCEDES = [-58.0306, -33.2524];
const FLORIDA = [-56.215, -34.0956];
const SAN_JOSE = [-56.7134, -34.3375];

const viajes = [
  // G1: Montevideo -> Paysandu por Ruta 1 y Ruta 3. Carga en el puerto y
  // descarga en Paysandu
  {
    matricula: "SBN4821",
    desde: ts(-18, "06:00"),
    etapas: [
      { hasta: ts(-18, "06:20"), recorrido: [MONTEVIDEO_PUERTO] },
      {
        hasta: ts(-18, "12:10"),
        recorrido: [
          MONTEVIDEO_PUERTO,
          SANTIAGO_VAZQUEZ,
          [-56.6977, -34.5832], // Puntas de Valdez (empalme Ruta 1 / Ruta 3)
          [-56.7134, -34.3375], // San Jose de Mayo
          [-56.8994, -33.5165], // Trinidad
          [-57.6343, -32.6917], // Young
          PAYSANDU
        ]
      },
      { hasta: ts(-18, "12:40"), recorrido: [PAYSANDU] }
    ]
  },
  // G2: Montevideo -> Rivera por Ruta 5, parado 35 minutos en Durazno por
  // la pinchadura
  {
    matricula: "SCK7354",
    desde: ts(-12, "07:00"),
    etapas: [
      { hasta: ts(-12, "07:25"), recorrido: [MONTEVIDEO_TRES_CRUCES] },
      {
        hasta: ts(-12, "10:40"),
        recorrido: [
          MONTEVIDEO_TRES_CRUCES,
          [-56.2215, -34.7262], // Las Piedras
          [-56.284, -34.5228], // Canelones
          [-56.215, -34.0956], // Florida
          DURAZNO
        ]
      },
      { hasta: ts(-12, "11:15"), recorrido: [DURAZNO] },
      {
        hasta: ts(-12, "15:20"),
        recorrido: [
          DURAZNO,
          [-56.5143, -32.8167], // Paso de los Toros
          [-55.9842, -31.7113], // Tacuarembo
          RIVERA
        ]
      },
      { hasta: ts(-12, "15:50"), recorrido: [RIVERA] }
    ]
  },
  // G3: Salto -> Montevideo por Ruta 3 (IAD2196, con el PNC vencido)
  {
    matricula: "IAD2196",
    desde: ts(-9, "05:30"),
    etapas: [
      { hasta: ts(-9, "05:50"), recorrido: [SALTO] },
      {
        hasta: ts(-9, "13:30"),
        recorrido: [
          SALTO,
          PAYSANDU,
          [-57.6343, -32.6917], // Young
          [-56.8994, -33.5165], // Trinidad
          [-56.7134, -34.3375], // San Jose de Mayo
          [-56.6977, -34.5832], // Puntas de Valdez
          SANTIAGO_VAZQUEZ,
          MONTEVIDEO_PUERTO
        ]
      },
      { hasta: ts(-9, "14:00"), recorrido: [MONTEVIDEO_PUERTO] }
    ]
  },
  // G4: Montevideo -> Colonia por Ruta 1, desviado por Ruta 22 y Ruta 50
  // (Tarariras) por el corte de la ruta. Llega al empalme con Ruta 22 a la
  // hora del incidente
  {
    matricula: "SCK7354",
    desde: ts(-5, "08:00"),
    etapas: [
      { hasta: ts(-5, "08:20"), recorrido: [MONTEVIDEO_PUERTO] },
      {
        hasta: ts(-5, "10:05"),
        recorrido: [
          MONTEVIDEO_PUERTO,
          SANTIAGO_VAZQUEZ,
          [-56.6195, -34.6331], // Libertad
          [-57.0432, -34.4198], // Ecilda Paullier (Ruta 1)
          EMPALME_RUTA_22 // km 120
        ]
      },
      {
        hasta: ts(-5, "11:45"),
        recorrido: [
          EMPALME_RUTA_22,
          [-57.6195, -34.2768], // Tarariras
          [-57.752, -34.396], // Ruta 50, Colonia Miguelete
          COLONIA
        ]
      },
      { hasta: ts(-5, "12:10"), recorrido: [COLONIA] }
    ]
  },
  // G7: Montevideo -> Mercedes por Ruta 1 y Ruta 2, con una segunda carga en
  // Libertad (excesos de carga explicito e implicito)
  {
    matricula: "SBN4821",
    desde: ts(-4, "07:00"),
    etapas: [
      { hasta: ts(-4, "07:20"), recorrido: [MONTEVIDEO_PUERTO] },
      {
        hasta: ts(-4, "08:15"),
        recorrido: [MONTEVIDEO_PUERTO, SANTIAGO_VAZQUEZ, LIBERTAD]
      },
      { hasta: ts(-4, "08:35"), recorrido: [LIBERTAD] },
      {
        hasta: ts(-4, "11:30"),
        recorrido: [
          LIBERTAD,
          [-57.3519, -34.3133], // Rosario
          [-57.3769, -33.8935], // Cardona
          MERCEDES
        ]
      },
      { hasta: ts(-4, "12:00"), recorrido: [MERCEDES] }
    ]
  },
  // G8: Montevideo -> Durazno por Ruta 5, parado 40 minutos en Florida
  // (evento no notificado)
  {
    matricula: "SCK7354",
    desde: ts(-15, "07:00"),
    etapas: [
      { hasta: ts(-15, "07:25"), recorrido: [MONTEVIDEO_TRES_CRUCES] },
      {
        hasta: ts(-15, "09:10"),
        recorrido: [
          MONTEVIDEO_TRES_CRUCES,
          [-56.2215, -34.7262], // Las Piedras
          [-56.284, -34.5228], // Canelones
          FLORIDA
        ]
      },
      { hasta: ts(-15, "09:50"), recorrido: [FLORIDA] },
      { hasta: ts(-15, "11:00"), recorrido: [FLORIDA, DURAZNO] },
      { hasta: ts(-15, "11:30"), recorrido: [DURAZNO] }
    ]
  },
  // G9: Paysandu -> Montevideo por Ruta 3 y Ruta 1, descarga en San Jose y
  // en el puerto (secuencia de eventos imposible)
  {
    matricula: "IAD2196",
    desde: ts(-25, "05:30"),
    etapas: [
      { hasta: ts(-25, "05:50"), recorrido: [PAYSANDU] },
      {
        hasta: ts(-25, "10:10"),
        recorrido: [
          PAYSANDU,
          [-57.6343, -32.6917], // Young
          [-56.8994, -33.5165], // Trinidad
          SAN_JOSE
        ]
      },
      { hasta: ts(-25, "10:40"), recorrido: [SAN_JOSE] },
      {
        hasta: ts(-25, "11:50"),
        recorrido: [
          SAN_JOSE,
          [-56.6977, -34.5832], // Puntas de Valdez
          SANTIAGO_VAZQUEZ,
          MONTEVIDEO_PUERTO
        ]
      },
      { hasta: ts(-25, "12:20"), recorrido: [MONTEVIDEO_PUERTO] }
    ]
  },
  // Sin guia: SBN4821 de Montevideo a Minas por Ruta 8 (infraccion
  // VIAJE_SIN_GUIA, 31 eventos)
  {
    matricula: "SBN4821",
    desde: ts(-3, "09:00"),
    hasta: ts(-3, "11:30"),
    recorrido: [
      MONTEVIDEO_TRES_CRUCES,
      [-56.0566, -34.8250], // Ruta 8, Paso Carrasco
      [-55.9586, -34.7172], // Pando
      [-55.6000, -34.5800], // Soca
      [-55.2386, -34.3759] // Minas
    ]
  },
  // Los cinco viajes sin guia de la infraccion recurrente
  // VIAJE_SIN_GUIA_RECURRENTE (la cantidad de eventos de cada uno esta en la
  // evidencia de su infraccion)
  // SCK7354 Montevideo -> Florida por Ruta 5 (25 eventos)
  {
    matricula: "SCK7354",
    desde: ts(-75, "07:00"),
    hasta: ts(-75, "09:00"),
    recorrido: [
      MONTEVIDEO_TRES_CRUCES,
      [-56.2215, -34.7262], // Las Piedras
      [-56.284, -34.5228], // Canelones
      [-56.215, -34.0956] // Florida
    ]
  },
  // SBN4821 Montevideo -> San Jose de Mayo por Ruta 1 y Ruta 3 (19 eventos)
  {
    matricula: "SBN4821",
    desde: ts(-61, "14:00"),
    hasta: ts(-61, "15:30"),
    recorrido: [
      MONTEVIDEO_PUERTO,
      SANTIAGO_VAZQUEZ,
      [-56.6977, -34.5832], // Puntas de Valdez
      [-56.7134, -34.3375] // San Jose de Mayo
    ]
  },
  // IAD2196 Montevideo -> Canelones por Ruta 5 (15 eventos)
  {
    matricula: "IAD2196",
    desde: ts(-47, "08:00"),
    hasta: ts(-47, "09:10"),
    recorrido: [
      MONTEVIDEO_TRES_CRUCES,
      [-56.2215, -34.7262], // Las Piedras
      [-56.284, -34.5228] // Canelones
    ]
  },
  // SCK7354 Montevideo -> Durazno por Ruta 5 (37 eventos)
  {
    matricula: "SCK7354",
    desde: ts(-33, "06:30"),
    hasta: ts(-33, "09:30"),
    recorrido: [
      MONTEVIDEO_TRES_CRUCES,
      [-56.2215, -34.7262], // Las Piedras
      [-56.284, -34.5228], // Canelones
      [-56.215, -34.0956], // Florida
      [-56.5236, -33.3806] // Durazno
    ]
  },
  // SBN4821 Montevideo -> Mercedes por Ruta 1 y Ruta 2 (49 eventos)
  {
    matricula: "SBN4821",
    desde: ts(-20, "07:00"),
    hasta: ts(-20, "11:00"),
    recorrido: [
      MONTEVIDEO_PUERTO,
      SANTIAGO_VAZQUEZ,
      [-56.6195, -34.6331], // Libertad
      [-57.3519, -34.3133], // Rosario
      [-57.3769, -33.8935], // Cardona
      [-58.0306, -33.2524] // Mercedes
    ]
  }
];

const eventos = viajes.flatMap(puntosViaje);

const borrados = db.eventos_tracking.deleteMany({ seed: true }).deletedCount;
// ordered: false para que un evento que ya hubiera mandado el simulador con
// el mismo id no corte el resto
try {
  db.eventos_tracking.insertMany(eventos, { ordered: false });
} catch (e) {
  if (!e.writeErrors || e.writeErrors.some(w => w.code !== 11000)) {
    throw e;
  }
}
print(
  "eventos_tracking: " + borrados + " borrados, " + eventos.length + " insertados"
);
