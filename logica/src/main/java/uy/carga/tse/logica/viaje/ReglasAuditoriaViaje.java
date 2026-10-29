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
import java.util.UUID;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoDescarga;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.enums.EtapaEvento;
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
     * Secuencia de eventos imposible: el fin es anterior al inicio, hay
     * eventos fuera del viaje (antes del inicio o despues del fin; el alta no
     * valida el orden de los timestamps, ver ReglasEvento) o una descarga
     * supera lo que el vehiculo llevaba.
     */
    public static Optional<NuevaInfraccion> secuenciaImposible(
        ViajeAuditable viaje
    ) {
        Instant inicio = viaje.inicio().getTimestamp();
        Instant fin = viaje.fin().getTimestamp();
        List<Map<String, Object>> inconsistencias = new ArrayList<>();
        if (fin.isBefore(inicio)) {
            inconsistencias.add(
                inconsistencia(
                    "FIN_ANTERIOR_AL_INICIO",
                    List.of(viaje.inicio().getId(), viaje.fin().getId())
                )
            );
        }

        BigDecimal carga = BigDecimal.ZERO;
        List<UUID> movimientos = new ArrayList<>();
        for (EventoViaje evento : viaje.eventos()) {
            if (evento.etapa() != EtapaEvento.DURANTE) {
                continue;
            }
            if (
                evento.getTimestamp().isBefore(inicio) ||
                evento.getTimestamp().isAfter(fin)
            ) {
                inconsistencias.add(
                    inconsistencia("FUERA_DEL_VIAJE", List.of(evento.getId()))
                );
            }
            BigDecimal peso = pesoDe(evento);
            if (peso == null) {
                continue;
            }
            movimientos.add(evento.getId());
            if (evento instanceof EventoCarga) {
                carga = carga.add(peso);
            } else if (peso.compareTo(carga) > 0) {
                Map<String, Object> descarga = inconsistencia(
                    "DESCARGA_MAYOR_A_LA_CARGA",
                    List.copyOf(movimientos)
                );
                descarga.put("cargaAntes", carga);
                descarga.put("pesoDescargado", peso);
                inconsistencias.add(descarga);
                // Se sigue como si hubiera descargado todo
                carga = BigDecimal.ZERO;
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
        List<UUID> movimientos = new ArrayList<>();
        List<UUID> hastaElMayor = List.of();
        for (EventoViaje evento : viaje.eventos()) {
            BigDecimal peso = pesoDe(evento);
            if (peso == null) {
                continue;
            }
            movimientos.add(evento.getId());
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
        evidencia.put("eventos", textos(hastaElMayor));
        evidencia.put("cargaAcumulada", mayor);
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
            if (entreMedio.stream().anyMatch(esperado::isInstance)) {
                continue;
            }

            Map<String, Object> evidencia = evidenciaBase(viaje);
            evidencia.put("pesajeAnterior", pesaje(anterior));
            evidencia.put("pesajeSiguiente", pesaje(siguiente));
            evidencia.put("diferencia", diferencia);
            evidencia.put("toleranciaKg", toleranciaKg);
            evidencia.put(
                "eventos",
                textos(entreMedio.stream().map(EventoViaje::getId).toList())
            );
            return Optional.of(
                infraccion(
                    TipoInfraccion.EVENTO_NO_NOTIFICADO,
                    viaje,
                    evidencia
                )
            );
        }
        return Optional.empty();
    }

    /**
     * Desvio de ruta (DA011): alguna posicion del viaje esta mas lejos de la
     * ruta esperada que la tolerancia. La evidencia es la posicion mas lejana.
     */
    public static Optional<NuevaInfraccion> desvioDeRuta(
        ViajeAuditable viaje,
        LineString rutaEsperada,
        List<PosicionTracking> posiciones,
        BigDecimal toleranciaMetros
    ) {
        double tolerancia = toleranciaMetros.doubleValue();
        PosicionTracking masLejana = null;
        double mayorDistancia = -1;
        int fueraDeTolerancia = 0;
        for (PosicionTracking posicion : posiciones) {
            double distancia = Polilineas.distanciaMetros(
                new Coordinate(posicion.longitud(), posicion.latitud()),
                rutaEsperada
            );
            if (distancia > tolerancia) {
                fueraDeTolerancia++;
            }
            if (distancia > mayorDistancia) {
                mayorDistancia = distancia;
                masLejana = posicion;
            }
        }
        if (fueraDeTolerancia == 0) {
            return Optional.empty();
        }

        Map<String, Object> ubicacion = new LinkedHashMap<>();
        ubicacion.put("latitud", masLejana.latitud());
        ubicacion.put("longitud", masLejana.longitud());
        Map<String, Object> evidencia = evidenciaBase(viaje);
        evidencia.put("timestamp", masLejana.timestamp().toString());
        evidencia.put("ubicacion", ubicacion);
        evidencia.put(
            "distanciaMetros",
            BigDecimal.valueOf(mayorDistancia).setScale(2, RoundingMode.HALF_UP)
        );
        evidencia.put("toleranciaMetros", toleranciaMetros);
        evidencia.put("posicionesFueraDeTolerancia", fueraDeTolerancia);
        evidencia.put("posicionesAuditadas", posiciones.size());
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

    private static Map<String, Object> inconsistencia(
        String motivo,
        List<UUID> eventos
    ) {
        Map<String, Object> inconsistencia = new LinkedHashMap<>();
        inconsistencia.put("motivo", motivo);
        inconsistencia.put("eventos", textos(eventos));
        return inconsistencia;
    }

    // La evidencia es JSON: los ids van como texto
    private static List<String> textos(List<UUID> ids) {
        return ids.stream().map(UUID::toString).toList();
    }

    private static Map<String, Object> pesaje(Pesaje pesaje) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("fecha", pesaje.timestamp().toString());
        datos.put("peso", pesaje.peso());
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
