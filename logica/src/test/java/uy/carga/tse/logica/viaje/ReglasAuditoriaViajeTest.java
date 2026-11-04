package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoDescarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoIncidente;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.Polilineas;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.pesaje.Pesaje;
import uy.carga.tse.logica.tracking.PosicionTracking;

class ReglasAuditoriaViajeTest {

    private static final Instant INICIO = Instant.parse("2026-10-20T10:00:00Z");
    private static final Instant FIN = Instant.parse("2026-10-20T18:00:00Z");
    private static final BigDecimal TOLERANCIA = new BigDecimal("100");

    // Montevideo -> Canelones, aproximadamente sobre la ruta 5
    private static final LineString RUTA =
        new GeometryFactory().createLineString(new Coordinate[] {
            new Coordinate(-56.1645, -34.9011),
            new Coordinate(-56.2840, -34.5228),
        });

    private final Guia guia = conId(new Guia());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final EventoInicio inicio = evento(new EventoInicio(), INICIO);
    private final EventoFin fin = evento(new EventoFin(), FIN);

    ReglasAuditoriaViajeTest() {
        guia.setEmpresa(conId(new Empresa()));
        vehiculo.setMatricula("SAB1234");
        vehiculo.setCapacidad(new BigDecimal("10000"));
        vehiculo.setPeso(new BigDecimal("8000"));
        guia.setFecha(LocalDate.of(2026, 10, 20));
    }

    private static <T extends EventoViaje> T evento(T evento, Instant cuando) {
        T conId = conId(evento);
        conId.setTimestamp(cuando);
        return conId;
    }

    private static EventoCarga carga(String hora, String peso) {
        EventoCarga carga = evento(new EventoCarga(), hora(hora));
        carga.setPeso(new BigDecimal(peso));
        return carga;
    }

    private static EventoDescarga descarga(String hora, String peso) {
        EventoDescarga descarga = evento(new EventoDescarga(), hora(hora));
        descarga.setPeso(new BigDecimal(peso));
        return descarga;
    }

    private static Instant hora(String hora) {
        return Instant.parse("2026-10-20T" + hora + ":00Z");
    }

    /** El viaje con esos eventos entre el inicio y el fin. */
    private ViajeAuditable viaje(EventoViaje... durante) {
        List<EventoViaje> eventos = new ArrayList<>();
        eventos.add(inicio);
        eventos.addAll(List.of(durante));
        eventos.add(fin);
        return new ViajeAuditable(guia, vehiculo, inicio, fin, eventos);
    }

    @Test
    void unViajeConCargasYDescargasCoherentesNoEsUnaSecuenciaImposible() {
        ViajeAuditable viaje = viaje(
            carga("11:00", "6000"),
            descarga("13:00", "2000"),
            descarga("15:00", "4000")
        );

        assertTrue(ReglasAuditoriaViaje.secuenciaImposible(viaje).isEmpty());
    }

    @Test
    void detectaUnaDescargaMayorALoQueLlevabaElVehiculo() {
        EventoCarga carga = carga("11:00", "1000");
        EventoDescarga descarga = descarga("13:00", "2000");

        NuevaInfraccion infraccion = ReglasAuditoriaViaje.secuenciaImposible(
            viaje(carga, descarga)
        ).orElseThrow();

        assertEquals(
            TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE,
            infraccion.tipo()
        );
        assertEquals(
            "SECUENCIA_DE_EVENTOS_IMPOSIBLE:" + guia.getId(),
            infraccion.claveHecho()
        );
        assertEquals(guia.getEmpresa().getId(), infraccion.empresaId());
        assertEquals(vehiculo.getId(), infraccion.vehiculoId());
        Map<?, ?> inconsistencia = inconsistencias(infraccion).getFirst();
        assertFalse(inconsistencia.containsKey("motivo"));
        assertEquals(new BigDecimal("1000"), inconsistencia.get("cargaAntes"));
        assertEquals(
            List.of(carga.getId().toString(), descarga.getId().toString()),
            ids(inconsistencia.get("eventos"))
        );
    }

    @Test
    void cadaEventoDeLaEvidenciaLlevaSuGuiaUbicacionYPeso() {
        EventoDescarga descarga = descarga("13:00", "2000");
        descarga.setUbicacion(
            new GeometryFactory().createPoint(new Coordinate(-56.2, -34.8))
        );

        NuevaInfraccion infraccion = ReglasAuditoriaViaje.secuenciaImposible(
            viaje(descarga)
        ).orElseThrow();

        @SuppressWarnings("unchecked")
        Map<?, ?> evento = (
            (List<Map<?, ?>>) inconsistencias(infraccion)
                .getFirst()
                .get("eventos")
        ).getFirst();
        assertEquals("DESCARGA", evento.get("tipo"));
        assertEquals(hora("13:00").toString(), evento.get("timestamp"));
        assertEquals(guia.getId().toString(), evento.get("guiaId"));
        assertEquals("2026-10-20", evento.get("fechaGuia"));
        assertEquals(
            Map.of("latitud", -34.8, "longitud", -56.2),
            evento.get("ubicacion")
        );
        assertEquals(new BigDecimal("2000"), evento.get("peso"));
    }

    @Test
    void unFinAnteriorAlInicioOUnEventoFueraDelViajeNoSonSecuenciaImposible() {
        fin.setTimestamp(hora("09:00"));
        EventoIncidente incidente = evento(
            new EventoIncidente(),
            hora("19:00")
        );

        assertTrue(
            ReglasAuditoriaViaje.secuenciaImposible(viaje(incidente)).isEmpty()
        );
    }

    @Test
    void noHayExcesoImplicitoDentroDeLaTolerancia() {
        ViajeAuditable viaje = viaje(
            carga("11:00", "6000"),
            carga("12:00", "4100")
        );

        assertTrue(
            ReglasAuditoriaViaje.excesoImplicito(viaje, TOLERANCIA).isEmpty()
        );
    }

    @Test
    void detectaElExcesoImplicitoConLaCargaAcumuladaMaxima() {
        EventoCarga primera = carga("11:00", "6000");
        EventoCarga segunda = carga("12:00", "5000");
        ViajeAuditable viaje = viaje(
            primera,
            segunda,
            descarga("13:00", "9000"),
            carga("14:00", "1000")
        );

        NuevaInfraccion infraccion = ReglasAuditoriaViaje.excesoImplicito(
            viaje,
            TOLERANCIA
        ).orElseThrow();

        assertEquals(
            TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO,
            infraccion.tipo()
        );
        assertEquals(
            new BigDecimal("11000"),
            infraccion.evidencia().get("cargaAcumulada")
        );
        assertEquals(
            new BigDecimal("900.000"),
            infraccion.evidencia().get("exceso")
        );
        assertEquals(
            new BigDecimal("8000"),
            infraccion.evidencia().get("pesoVehiculo")
        );
        assertEquals(
            List.of(primera.getId().toString(), segunda.getId().toString()),
            ids(infraccion.evidencia().get("eventos"))
        );
    }

    @Test
    void unAumentoDePesoConUnaCargaEntreMedioEstaNotificado() {
        ViajeAuditable viaje = viaje(carga("12:00", "5000"));
        List<Pesaje> pesajes = List.of(
            pesaje("11:00", "15000"),
            pesaje("13:00", "20000")
        );

        assertTrue(
            ReglasAuditoriaViaje.eventoNoNotificado(
                viaje,
                pesajes,
                TOLERANCIA
            ).isEmpty()
        );
    }

    @Test
    void detectaUnaBajaDePesoSinDescargaEntreMedio() {
        // La carga no explica una baja de peso
        EventoCarga carga = carga("12:00", "500");
        ViajeAuditable viaje = viaje(carga);
        List<Pesaje> pesajes = List.of(
            pesaje("11:00", "20000"),
            pesaje("13:00", "15000")
        );

        NuevaInfraccion infraccion = ReglasAuditoriaViaje.eventoNoNotificado(
            viaje,
            pesajes,
            TOLERANCIA
        ).orElseThrow();

        assertEquals(TipoInfraccion.EVENTO_NO_NOTIFICADO, infraccion.tipo());
        assertEquals(
            new BigDecimal("-5000"),
            infraccion.evidencia().get("diferencia")
        );
        assertEquals(
            List.of(carga.getId().toString()),
            ids(infraccion.evidencia().get("eventos"))
        );
        // Cada pesaje dice en que balanza (nodo) se registro
        assertEquals(
            "balanzas-este",
            ((Map<?, ?>) infraccion.evidencia().get("pesajeAnterior")).get(
                "balanza"
            )
        );
    }

    @Test
    void ignoraLasDiferenciasDentroDeLaToleranciaYLosPesajesFueraDelViaje() {
        List<Pesaje> pesajes = List.of(
            // Antes del inicio: no se compara con el siguiente
            pesaje("08:00", "5000"),
            pesaje("11:00", "15000"),
            pesaje("13:00", "15080")
        );

        assertTrue(
            ReglasAuditoriaViaje.eventoNoNotificado(
                viaje(),
                pesajes,
                TOLERANCIA
            ).isEmpty()
        );
    }

    @Test
    void noHayDesvioSiTodasLasPosicionesEstanCercaDeLaRuta() {
        List<PosicionTracking> posiciones = List.of(
            posicion("11:00", -56.1645, -34.9011),
            posicion("12:00", -56.2242, -34.7120)
        );

        assertTrue(
            ReglasAuditoriaViaje.desvioDeRuta(
                viaje(),
                RUTA,
                posiciones,
                new BigDecimal("500")
            ).isEmpty()
        );
    }

    @Test
    void detectaElDesvioConTodosLosEventosDeTracking() {
        List<PosicionTracking> posiciones = List.of(
            posicion("11:00", -56.1645, -34.9011),
            // ~1 km al este de la ruta
            posicion("12:00", -56.2130, -34.7120),
            // ~10 km al este de la ruta
            posicion("13:00", -56.1150, -34.7120)
        );

        NuevaInfraccion infraccion = ReglasAuditoriaViaje.desvioDeRuta(
            viaje(),
            RUTA,
            posiciones,
            new BigDecimal("500")
        ).orElseThrow();

        assertEquals(TipoInfraccion.DESVIO_DE_RUTA, infraccion.tipo());
        assertEquals("DESVIO_DE_RUTA:" + guia.getId(), infraccion.claveHecho());
        assertEquals(
            2,
            infraccion.evidencia().get("posicionesFueraDeTolerancia")
        );
        assertEquals(3, infraccion.evidencia().get("posicionesAuditadas"));
        @SuppressWarnings("unchecked")
        List<Map<?, ?>> eventos = (List<Map<?, ?>>) infraccion
            .evidencia()
            .get("eventosTracking");
        assertEquals(
            List.of(false, true, true),
            eventos
                .stream()
                .map(e -> e.get("fueraDeTolerancia"))
                .toList()
        );
        assertEquals(
            Map.of(
                "matricula",
                "SAB1234",
                "timestamp",
                hora("13:00").toString(),
                "ubicacion",
                Map.of("latitud", -34.7120, "longitud", -56.1150),
                "fueraDeTolerancia",
                true
            ),
            eventos.get(2)
        );
        BigDecimal distancia = (BigDecimal) infraccion
            .evidencia()
            .get("mayorDesvioMetros");
        assertTrue(
            distancia.compareTo(new BigDecimal("9000")) > 0 &&
                distancia.compareTo(new BigDecimal("11000")) < 0,
            "distancia " + distancia
        );
        assertEquals(
            RUTA,
            Polilineas.decodificar(
                (String) infraccion.evidencia().get("rutaEsperada")
            )
        );
    }

    private static Pesaje pesaje(String hora, String peso) {
        return new Pesaje(
            "SAB1234",
            hora(hora),
            new BigDecimal(peso),
            "balanzas-este"
        );
    }

    private static PosicionTracking posicion(
        String hora,
        double longitud,
        double latitud
    ) {
        return new PosicionTracking(hora(hora), longitud, latitud);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> ids(Object eventos) {
        return ((List<Map<?, ?>>) eventos)
            .stream()
            .map(e -> (Object) e.get("id"))
            .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<?, ?>> inconsistencias(NuevaInfraccion infraccion) {
        return (List<Map<?, ?>>) Optional.of(infraccion)
            .map(i -> i.evidencia().get("inconsistencias"))
            .orElseThrow();
    }
}
