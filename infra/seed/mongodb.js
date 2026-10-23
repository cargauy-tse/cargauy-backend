// Eventos de tracking de desarrollo (los corre seed.sh contra
// cargauy_tracking). Un punto cada 5 minutos a lo largo de cada recorrido,
// entre el inicio y el fin del viaje que registro postgis.sql: los horarios
// tienen que coincidir con los de ese archivo.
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
      if (avance <= tramo.largo) {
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

const MONTEVIDEO_PUERTO = [-56.2105, -34.8941];
const MONTEVIDEO_TRES_CRUCES = [-56.1645, -34.8695];
const SANTIAGO_VAZQUEZ = [-56.3509, -34.7902];

const viajes = [
  // G1: Montevideo -> Paysandu por Ruta 1 y Ruta 3
  {
    matricula: "SBN4821",
    desde: ts(-18, "06:00"),
    hasta: ts(-18, "12:40"),
    recorrido: [
      MONTEVIDEO_PUERTO,
      SANTIAGO_VAZQUEZ,
      [-56.6977, -34.5832], // Puntas de Valdez (empalme Ruta 1 / Ruta 3)
      [-56.7134, -34.3375], // San Jose de Mayo
      [-56.8994, -33.5165], // Trinidad
      [-57.6343, -32.6917], // Young
      [-58.0756, -32.3214] // Paysandu
    ]
  },
  // G2: Montevideo -> Rivera por Ruta 5
  {
    matricula: "SCK7354",
    desde: ts(-12, "07:00"),
    hasta: ts(-12, "15:50"),
    recorrido: [
      MONTEVIDEO_TRES_CRUCES,
      [-56.2215, -34.7262], // Las Piedras
      [-56.2840, -34.5228], // Canelones
      [-56.2150, -34.0956], // Florida
      [-56.5236, -33.3806], // Durazno
      [-56.5143, -32.8167], // Paso de los Toros
      [-55.9842, -31.7113], // Tacuarembo
      [-55.5507, -30.9053] // Rivera
    ]
  },
  // G3: Salto -> Montevideo por Ruta 3 (IAD2196, con el PNC vencido)
  {
    matricula: "IAD2196",
    desde: ts(-9, "05:30"),
    hasta: ts(-9, "14:00"),
    recorrido: [
      [-57.9612, -31.388], // Salto
      [-58.0756, -32.3214], // Paysandu
      [-57.6343, -32.6917], // Young
      [-56.8994, -33.5165], // Trinidad
      [-56.7134, -34.3375], // San Jose de Mayo
      [-56.6977, -34.5832], // Puntas de Valdez
      SANTIAGO_VAZQUEZ,
      MONTEVIDEO_PUERTO
    ]
  },
  // G4: Montevideo -> Colonia por Ruta 1, desviado por Ruta 22 y Ruta 50
  // (Tarariras) por el corte de la ruta
  {
    matricula: "SCK7354",
    desde: ts(-5, "08:00"),
    hasta: ts(-5, "12:10"),
    recorrido: [
      MONTEVIDEO_PUERTO,
      SANTIAGO_VAZQUEZ,
      [-56.6195, -34.6331], // Libertad
      [-57.0432, -34.4198], // Ecilda Paullier (Ruta 1)
      [-57.2340, -34.3683], // empalme Ruta 22, km 120
      [-57.6195, -34.2768], // Tarariras
      [-57.7520, -34.3960], // Ruta 50, Colonia Miguelete
      [-57.8400, -34.4626] // Colonia del Sacramento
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
  }
];

const eventos = viajes.flatMap(v =>
  puntos(v.matricula, v.recorrido, v.desde, v.hasta)
);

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
