package uy.carga.tse.logica.viaje;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoDescarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoIncidente;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.Polilineas;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.pesaje.Pesaje;
import uy.carga.tse.logica.tracking.PosicionTracking;

/**
 * Reglas de las auditorias de un viaje finalizado , sin acceso a la
 * base ni a sistemas externos. Cada regla genera a lo sumo una infraccion por
 * guia y tipo: la clave del hecho es {@code <tipo>:<id guia>}, asi que volver
 * a auditar el viaje (reintento, fin reemplazado, evento que llego tarde) no
 * genera otro caso. La evidencia sigue DA005.
 * <p>
 * La carga del vehiculo se reconstruye con los eventos de carga y descarga
 * en orden cronologico, empezando vacio en el inicio del viaje.
 */
public final class ReglasAuditoriaViaje {

    private ReglasAuditoriaViaje() {}

    /**
     * Secuencia de eventos imposible: una descarga supera lo que el vehiculo
     * llevaba. Cada inconsistencia lleva las cargas y descargas que la
     * forman: desde la anterior (o el inicio) hasta la descarga.
     */
    public static Optional<NuevaInfraccion> secuenciaImposible(
        ViajeAuditable viaje
    ) {
        List<Map<String, Object>> inconsistencias = new ArrayList<>();
        BigDecimal carga = BigDecimal.ZERO;
        List<EventoViaje> movimientos = new ArrayList<>();
        for (EventoViaje evento : viaje.eventos()) {
            BigDecimal peso = pesoDe(evento);
            if (peso == null) {
                continue;
            }
            movimientos.add(evento);
            if (evento instanceof EventoCarga) {
                carga = carga.add(peso);
            } else if (peso.compareTo(carga) > 0) {
                Map<String, Object> inconsistencia = new LinkedHashMap<>();
                inconsistencia.put("cargaAntes", carga);
                inconsistencia.put("pesoDescargado", peso);
                inconsistencia.put("eventos", eventos(viaje, movimientos));
                inconsistencias.add(inconsistencia);
                // Se sigue como si hubiera descargado todo
                carga = BigDecimal.ZERO;
                movimientos.clear();
            } else {
                carga = carga.subtract(peso);
            }
        }
        if (inconsistencias.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Object> evidencia = evidenciaBase(viaje);
        evidencia.put("inconsistencias", inconsistencias);
        return Optional.of(
            infraccion(
                TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE,
                viaje,
                evidencia
            )
        );
    }

    /**
     * Exceso de carga implicito: en algun momento la carga acumulada segun
     * los eventos supera la capacidad declarada mas la tolerancia.
     */
    public static Optional<NuevaInfraccion> excesoImplicito(
        ViajeAuditable viaje,
        BigDecimal toleranciaKg
    ) {
        BigDecimal capacidad = viaje.vehiculo().getCapacidad();
        BigDecimal maximoPermitido = capacidad
            .add(toleranciaKg)
            .setScale(3, RoundingMode.HALF_UP);

        BigDecimal carga = BigDecimal.ZERO;
        BigDecimal mayor = BigDecimal.ZERO;
        List<EventoViaje> movimientos = new ArrayList<>();
        List<EventoViaje> hastaElMayor = List.of();
        for (EventoViaje evento : viaje.eventos()) {
            BigDecimal peso = pesoDe(evento);
            if (peso == null) {
                continue;
            }
            movimientos.add(evento);
            carga =
                evento instanceof EventoCarga
                    ? carga.add(peso)
                    : carga.subtract(peso).max(BigDecimal.ZERO);
            if (carga.compareTo(mayor) > 0) {
                mayor = carga;
                hastaElMayor = List.copyOf(movimientos);
            }
        }
        if (mayor.compareTo(maximoPermitido) <= 0) {
            return Optional.empty();
        }

        Map<String, Object> evidencia = evidenciaBase(viaje);
        evidencia.put("eventos", eventos(viaje, hastaElMayor));
        evidencia.put("cargaAcumulada", mayor);
        evidencia.put("pesoVehiculo", viaje.vehiculo().getPeso());
        evidencia.put("capacidad", capacidad);
        evidencia.put("toleranciaKg", toleranciaKg);
        evidencia.put("cargaMaximaPermitida", maximoPermitido);
        evidencia.put("exceso", mayor.subtract(maximoPermitido));
        return Optional.of(
            infraccion(
                TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO,
                viaje,
                evidencia
            )
        );
    }

    /**
     * Evento no notificado: entre dos pesajes consecutivos del viaje el peso
     * cambia mas que la tolerancia y no hay un evento que lo explique (una
     * carga si aumento, una descarga si bajo). Toma el primer par que no
     * cumple.
     *
     * @param pesajes pesajes del vehiculo; se usan los que caen dentro del
     *                viaje
     */
    public static Optional<NuevaInfraccion> eventoNoNotificado(
        ViajeAuditable viaje,
        List<Pesaje> pesajes,
        BigDecimal toleranciaKg
    ) {
        Instant inicio = viaje.inicio().getTimestamp();
        Instant fin = viaje.fin().getTimestamp();
        List<Pesaje> delViaje = pesajes
            .stream()
            .filter(
                p ->
                    !p.timestamp().isBefore(inicio) &&
                    !p.timestamp().isAfter(fin)
            )
            .sorted(Comparator.comparing(Pesaje::timestamp))
            .toList();

        for (int i = 1; i < delViaje.size(); i++) {
            Pesaje anterior = delViaje.get(i - 1);
            Pesaje siguiente = delViaje.get(i);
            BigDecimal diferencia = siguiente.peso().subtract(anterior.peso());
            if (diferencia.abs().compareTo(toleranciaKg) <= 0) {
                continue;
            }
            List<EventoViaje> entreMedio = viaje
                .eventos()
                .stream()
                .filter(
                    e ->
                        e.getTimestamp().isAfter(anterior.timestamp()) &&
                        !e.getTimestamp().isAfter(siguiente.timestamp())
                )
                .toList();
            Class<? extends EventoViaje> esperado =
                diferencia.signum() > 0
                    ? EventoCarga.class
                    : EventoDescarga.class;
            if (entreMedio.stream().noneMatch(esperado::isInstance)) {
                Map<String, Object> evidencia = evidenciaBase(viaje);
                evidencia.put("pesajeAnterior", pesaje(anterior));
                evidencia.put("pesajeSiguiente", pesaje(siguiente));
                evidencia.put("diferencia", diferencia);
                evidencia.put("toleranciaKg", toleranciaKg);
                evidencia.put("eventos", eventos(viaje, entreMedio));
                return Optional.of(
                    infraccion(
                        TipoInfraccion.EVENTO_NO_NOTIFICADO,
                        viaje,
                        evidencia
                    )
                );
            }
        }
        return Optional.empty();
    }

    /**
     * Desvio de ruta (DA011): alguna posicion del viaje esta mas lejos de la
     * ruta esperada que la tolerancia. La evidencia lleva la ruta esperada
     * (Encoded Polyline, como la devuelve GET /guias/{id}/ruta) y todos los
     * eventos de tracking del viaje, cada uno marcando si quedo fuera de
     * tolerancia.
     */
    public static Optional<NuevaInfraccion> desvioDeRuta(
        ViajeAuditable viaje,
        LineString rutaEsperada,
        List<PosicionTracking> posiciones,
        BigDecimal toleranciaMetros
    ) {
        String matricula = viaje.vehiculo().getMatricula();
        double tolerancia = toleranciaMetros.doubleValue();
        double mayorDistancia = 0;
        int fueraDeTolerancia = 0;
        List<Map<String, Object>> eventosTracking = new ArrayList<>();
        for (PosicionTracking posicion : posiciones) {
            double distancia = Polilineas.distanciaMetros(
                new Coordinate(posicion.longitud(), posicion.latitud()),
                rutaEsperada
            );
            boolean fuera = distancia > tolerancia;
            if (fuera) {
                fueraDeTolerancia++;
            }
            mayorDistancia = Math.max(mayorDistancia, distancia);
            Map<String, Object> evento = posicion.aEvidencia(matricula);
            evento.put("fueraDeTolerancia", fuera);
            eventosTracking.add(evento);
        }
        if (fueraDeTolerancia == 0) {
            return Optional.empty();
        }

        Map<String, Object> evidencia = evidenciaBase(viaje);
        evidencia.put("toleranciaMetros", toleranciaMetros);
        evidencia.put(
            "mayorDesvioMetros",
            BigDecimal.valueOf(mayorDistancia).setScale(2, RoundingMode.HALF_UP)
        );
        evidencia.put("posicionesFueraDeTolerancia", fueraDeTolerancia);
        evidencia.put("posicionesAuditadas", posiciones.size());
        evidencia.put("rutaEsperada", Polilineas.codificar(rutaEsperada));
        evidencia.put("eventosTracking", eventosTracking);
        return Optional.of(
            infraccion(TipoInfraccion.DESVIO_DE_RUTA, viaje, evidencia)
        );
    }

    /** Peso de una carga o descarga; null si el evento no mueve carga. */
    private static BigDecimal pesoDe(EventoViaje evento) {
        return switch (evento) {
            case EventoCarga carga -> carga.getPeso();
            case EventoDescarga descarga -> descarga.getPeso();
            default -> null;
        };
    }

    // La evidencia es JSON: ids, fechas e instantes van como texto
    private static List<Map<String, Object>> eventos(
        ViajeAuditable viaje,
        List<EventoViaje> eventos
    ) {
        return eventos
            .stream()
            .map(evento -> evento(viaje, evento))
            .toList();
    }

    private static Map<String, Object> evento(
        ViajeAuditable viaje,
        EventoViaje evento
    ) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("id", evento.getId().toString());
        datos.put("tipo", tipoDe(evento));
        datos.put("timestamp", evento.getTimestamp().toString());
        // Todos los eventos son de la guia auditada
        datos.put("guiaId", viaje.guia().getId().toString());
        datos.put(
            "fechaGuia",
            viaje.guia().getFecha() == null
                ? null
                : viaje.guia().getFecha().toString()
        );
        datos.put("ubicacion", ubicacion(evento.getUbicacion()));
        datos.put("peso", pesoDe(evento));
        return datos;
    }

    private static String tipoDe(EventoViaje evento) {
        return switch (evento) {
            case EventoInicio inicio -> "INICIO";
            case EventoCarga carga -> "CARGA";
            case EventoDescarga descarga -> "DESCARGA";
            case EventoIncidente incidente -> "INCIDENTE";
            case EventoFin fin -> "FIN";
            default -> evento.getClass().getSimpleName();
        };
    }

    /** Null si el evento no tiene ubicacion. */
    private static Map<String, Object> ubicacion(Point punto) {
        if (punto == null) {
            return null;
        }
        Map<String, Object> ubicacion = new LinkedHashMap<>();
        ubicacion.put("latitud", punto.getY());
        ubicacion.put("longitud", punto.getX());
        return ubicacion;
    }

    private static Map<String, Object> pesaje(Pesaje pesaje) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("fecha", pesaje.timestamp().toString());
        datos.put("peso", pesaje.peso());
        datos.put("balanza", pesaje.balanza());
        return datos;
    }

    private static Map<String, Object> evidenciaBase(ViajeAuditable viaje) {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("guiaId", viaje.guia().getId().toString());
        evidencia.put("matricula", viaje.vehiculo().getMatricula());
        evidencia.put("inicioViaje", viaje.inicio().getTimestamp().toString());
        evidencia.put("finViaje", viaje.fin().getTimestamp().toString());
        return evidencia;
    }

    private static NuevaInfraccion infraccion(
        TipoInfraccion tipo,
        ViajeAuditable viaje,
        Map<String, Object> evidencia
    ) {
        return new NuevaInfraccion(
            tipo,
            viaje.guia().getEmpresa().getId(),
            viaje.vehiculo().getId(),
            NuevaInfraccion.clave(tipo, viaje.guia().getId()),
            evidencia
        );
    }
}
