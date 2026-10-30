package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

class ActaInfraccionPdfTest {

    private static final Instant DETECTADA = Instant.parse(
        "2026-10-12T15:00:00Z"
    );
    private static final Instant LIMITE = DETECTADA.plus(Duration.ofDays(5));
    private static final UUID ID = UUID.fromString(
        "3f2a9c1b-0000-4000-8000-000000000001"
    );
    private static final String GUIA = "7d1e4a20-0000-4000-8000-000000000002";

    @Test
    void generaUnPdf() {
        byte[] pdf = ActaInfraccionPdf.generar(
            datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null),
            DETECTADA
        );

        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    @Test
    void muestraLosDatosDelCasoLaEmpresaYElVehiculo() {
        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null)
        );

        assertTrue(acta.contains("Nº 3F2A9C1B"));
        assertTrue(acta.contains("Exceso de carga explícito"));
        // En hora de Uruguay
        assertTrue(acta.contains("12/10/2026 12:00"));
        assertTrue(acta.contains("Transportes del Este S.A."));
        assertTrue(acta.contains("Volvo"));
    }

    @Test
    void formateaLaEvidenciaConEtiquetasYUnidades() {
        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null)
        );

        assertTrue(acta.contains("Peso registrado"));
        assertTrue(acta.contains("31.250,5 kg"));
        assertTrue(acta.contains("Fecha del pesaje"));
        assertTrue(acta.contains("12/10/2026 11:30:00"));
    }

    @Test
    void entiendeInstantesConOffsetYUnidadesEnElNombre() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("finDesvio", "2026-10-24T14:30:00+00:00");
        evidencia.put("distanciaMaximaMetros", 18650);

        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null)
        );

        assertTrue(acta.contains("24/10/2026 11:30:00"));
        assertTrue(acta.contains("Distancia maxima"));
        assertTrue(acta.contains("18.650 m"));
    }

    @Test
    void indicaQueTodaviaNoHayDescargoNiResolucion() {
        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null)
        );

        assertTrue(acta.contains("Todavía no se presentó descargo."));
        assertTrue(acta.contains("La empresa puede presentarlo hasta el"));
        assertTrue(acta.contains("Todavía no hay resolución."));
    }

    @Test
    void indicaQueSeResolvioSinDescargo() {
        String acta = xhtml(
            datos(EstadoInfraccion.CONFIRMADA, exceso(), null, "Vencio")
        );

        assertTrue(acta.contains("No se presentó descargo."));
        assertFalse(acta.contains("Todavía no se presentó descargo."));
    }

    @Test
    void muestraElDescargoYLaResolucion() {
        String acta = xhtml(
            datos(
                EstadoInfraccion.DESESTIMADA,
                exceso(),
                "La balanza estaba descalibrada.\nAdjuntamos el informe.",
                "Se verifico la falla de la balanza."
            )
        );

        assertTrue(
            acta.contains(
                "La balanza estaba descalibrada.<br/>Adjuntamos el informe."
            )
        );
        assertTrue(acta.contains("Se verifico la falla de la balanza."));
        assertTrue(acta.contains("estado-DESESTIMADA"));
        assertFalse(acta.contains("Todavía no hay resolución."));
    }

    @Test
    void escapaElTextoLibre() {
        byte[] pdf = ActaInfraccionPdf.generar(
            datos(
                EstadoInfraccion.EN_DESCARGO,
                exceso(),
                "<b>Tara & carga</b> \u0007",
                null
            ),
            DETECTADA
        );
        String acta = xhtml(
            datos(
                EstadoInfraccion.EN_DESCARGO,
                exceso(),
                "<b>Tara & carga</b> \u0007",
                null
            )
        );

        assertTrue(pdf.length > 0);
        assertTrue(acta.contains("&lt;b&gt;Tara &amp; carga&lt;/b&gt;"));
        assertFalse(acta.contains("\u0007"));
    }

    @Test
    void armaTablasConLasListasYPasaALaFichaLoComun() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("toleranciaMetros", new BigDecimal("50"));
        evidencia.put(
            "eventosTracking",
            List.of(posicion(false), posicion(true))
        );

        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null)
        );

        assertTrue(acta.contains("Posiciones registradas por el tracking"));
        assertTrue(acta.contains("<tr class=\"alerta\">"));
        assertTrue(acta.contains("-34.901230, -56.164530"));
        // La matricula de cada fila pasa a la ficha y no va como columna
        assertTrue(acta.contains("Matrícula"));
        assertFalse(acta.contains("<th>Matrícula</th>"));
    }

    @Test
    void recortaLasTablasMuyLargas() {
        List<Map<String, Object>> posiciones = IntStream.range(
            0,
            ActaInfraccionPdf.MAXIMO_FILAS + 10
        )
            .mapToObj(i -> posicion(false))
            .toList();

        String acta = xhtml(
            datos(
                EstadoInfraccion.NOTIFICADA,
                Map.of("eventosTracking", posiciones),
                null,
                null
            )
        );

        assertTrue(
            acta.contains(
                "Se muestran los primeros " +
                    ActaInfraccionPdf.MAXIMO_FILAS +
                    " de " +
                    posiciones.size()
            )
        );
    }

    @Test
    void muestraEnBloquesLasListasAnidadas() {
        Map<String, Object> inconsistencia = new LinkedHashMap<>();
        inconsistencia.put("cargaAntes", 1000);
        inconsistencia.put("pesoDescargado", 3000);
        inconsistencia.put("eventos", List.of(evento("CARGA")));

        String acta = xhtml(
            datos(
                EstadoInfraccion.NOTIFICADA,
                Map.of("inconsistencias", List.of(inconsistencia)),
                null,
                null
            )
        );

        assertTrue(acta.contains("Inconsistencia 1"));
        assertTrue(acta.contains("3.000 kg"));
        assertTrue(acta.contains("<td>Carga</td>"));
    }

    @Test
    void indicaQueNoHayVehiculo() {
        DatosActaInfraccion sinVehiculo = new DatosActaInfraccion(
            ID,
            TipoInfraccion.VIAJE_SIN_GUIA,
            EstadoInfraccion.NOTIFICADA,
            Map.of(),
            DETECTADA,
            LIMITE,
            UUID.randomUUID(),
            "Transportes del Este",
            "Transportes del Este S.A.",
            "1234",
            "Ruta 8 km 20",
            null,
            null,
            null,
            null,
            null,
            null,
            null
        );

        String acta = xhtml(sinVehiculo);

        assertTrue(
            acta.contains("La infracción no está asociada a un vehículo.")
        );
        assertTrue(acta.contains("No se registró evidencia"));
    }

    @Test
    void ordenaLaFichaSegunElRazonamientoYNoRepiteLaMatricula() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        // Como lo devuelve el jsonb de Postgres: claves cortas primero
        evidencia.put("exceso", new BigDecimal("1250.5"));
        evidencia.put("matricula", "SAB1234");
        evidencia.put("finViaje", "2026-10-12T18:00:00Z");
        evidencia.put("inicioViaje", "2026-10-12T12:00:00Z");
        evidencia.put("capacidad", 28000);

        String ficha = seccionEvidencia(
            xhtml(datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null))
        );

        assertTrue(
            ficha.indexOf("Inicio del viaje") < ficha.indexOf("Fin del viaje")
        );
        assertTrue(
            ficha.indexOf("Capacidad de carga") < ficha.indexOf("Exceso")
        );
        assertFalse(ficha.contains("Matrícula"));
    }

    @Test
    void explicaElExcesoDeCargaExplicito() {
        Map<String, Object> evidencia = exceso();
        evidencia.put("pesoVehiculo", 15000);
        evidencia.put("toleranciaKg", 500);
        evidencia.put("pesoMaximoPermitido", 43500);
        evidencia.put("pesoRegistrado", 45000);

        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null)
        );

        assertTrue(
            acta.contains(
                "El 12/10/2026 a las 11:30 se registró en un pesaje un peso" +
                    " de 45.000 kg para el vehículo de matrícula SAB1234."
            )
        );
        assertTrue(
            acta.contains("El peso registrado superó ese máximo en 1.500 kg.")
        );
    }

    @Test
    void explicaLaSecuenciaImposibleConLaCargaAcumulada() {
        Map<String, Object> inconsistencia = new LinkedHashMap<>();
        inconsistencia.put("cargaAntes", 1000);
        inconsistencia.put("pesoDescargado", 3000);
        inconsistencia.put(
            "eventos",
            List.of(evento("CARGA", 1000), evento("DESCARGA", 3000))
        );
        Map<String, Object> evidencia = viaje();
        evidencia.put("inconsistencias", List.of(inconsistencia));

        String acta = xhtml(
            datos(TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE, evidencia)
        );

        assertTrue(acta.contains("Se detectó una inconsistencia"));
        assertTrue(
            acta.contains(
                "Se notificó una descarga de 3.000 kg cuando el vehículo" +
                    " llevaba 1.000 kg, es decir, 2.000 kg más de lo cargado."
            )
        );
        assertTrue(acta.contains("<th class=\"num\">Carga acumulada</th>"));
        // La descarga que deja la carga en negativo, resaltada
        assertTrue(acta.contains("<td class=\"num\">-2.000 kg</td>"));
        assertTrue(acta.contains("<tr class=\"alerta\">"));
    }

    @Test
    void explicaElEventoNoNotificadoConLosPesajesYLosEventos() {
        Map<String, Object> evidencia = viaje();
        evidencia.put(
            "pesajeAnterior",
            Map.of("fecha", "2026-10-12T13:00:00Z", "peso", 20000)
        );
        evidencia.put(
            "pesajeSiguiente",
            Map.of("fecha", "2026-10-12T16:00:00Z", "peso", 25000)
        );
        evidencia.put("diferencia", 5000);
        evidencia.put("toleranciaKg", 500);
        evidencia.put("eventos", List.of(evento("INCIDENTE", null)));

        String acta = xhtml(
            datos(TipoInfraccion.EVENTO_NO_NOTIFICADO, evidencia)
        );

        assertTrue(acta.contains("aumentó 5.000 kg de peso"));
        assertTrue(acta.contains("el único evento que sí se notificó"));
        assertTrue(acta.contains("20.000 kg el 12/10/2026 10:00"));
        assertTrue(
            acta.indexOf("<td>Pesaje</td>") < acta.indexOf("<td>Incidente</td>")
        );
    }

    @Test
    void sinLosDatosParaExplicarlaMuestraLaEvidenciaGenerica() {
        Map<String, Object> inconsistencia = new LinkedHashMap<>();
        inconsistencia.put("eventos", List.of(evento("CARGA")));

        // Sin el inicio del viaje
        String acta = xhtml(
            datos(
                TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE,
                Map.of("inconsistencias", List.of(inconsistencia))
            )
        );

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("Inconsistencia 1"));
    }

    // ---- ayudas ----

    private static String seccionEvidencia(String acta) {
        return acta.substring(
            acta.indexOf("Evidencia registrada"),
            acta.indexOf("Descargo de la empresa")
        );
    }

    private static DatosActaInfraccion datos(
        TipoInfraccion tipo,
        Map<String, Object> evidencia
    ) {
        DatosActaInfraccion base = datos(
            EstadoInfraccion.NOTIFICADA,
            evidencia,
            null,
            null
        );
        return new DatosActaInfraccion(
            base.id(),
            tipo,
            base.estado(),
            base.evidencia(),
            base.creado(),
            base.limiteDescargo(),
            base.empresaId(),
            base.empresaNombre(),
            base.empresaRazonSocial(),
            base.empresaNumero(),
            base.empresaDireccion(),
            base.matricula(),
            base.vehiculoMarca(),
            base.vehiculoModelo(),
            null,
            null,
            null,
            null
        );
    }

    private static Map<String, Object> viaje() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("guiaId", GUIA);
        evidencia.put("matricula", "SAB1234");
        evidencia.put("inicioViaje", "2026-10-12T12:00:00Z");
        evidencia.put("finViaje", "2026-10-12T18:00:00Z");
        return evidencia;
    }

    private static String xhtml(DatosActaInfraccion datos) {
        return ActaInfraccionPdf.xhtml(datos, DETECTADA);
    }

    private static DatosActaInfraccion datos(
        EstadoInfraccion estado,
        Map<String, Object> evidencia,
        String descargo,
        String fundamento
    ) {
        return new DatosActaInfraccion(
            ID,
            TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
            estado,
            evidencia,
            DETECTADA,
            LIMITE,
            UUID.randomUUID(),
            "Transportes del Este",
            "Transportes del Este S.A.",
            "1234",
            "Ruta 8 km 20",
            "SAB1234",
            "Volvo",
            "FH 540",
            descargo,
            descargo == null ? null : DETECTADA.plus(Duration.ofDays(1)),
            fundamento,
            fundamento == null ? null : DETECTADA.plus(Duration.ofDays(6))
        );
    }

    private static Map<String, Object> exceso() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("matricula", "SAB1234");
        evidencia.put("fechaPesaje", "2026-10-12T14:30:00Z");
        evidencia.put("pesoRegistrado", new BigDecimal("31250.5"));
        evidencia.put("capacidad", 28000);
        return evidencia;
    }

    private static Map<String, Object> posicion(boolean fuera) {
        Map<String, Object> posicion = new LinkedHashMap<>();
        posicion.put("matricula", "SAB1234");
        posicion.put("timestamp", "2026-10-12T14:30:00Z");
        posicion.put(
            "ubicacion",
            Map.of("latitud", -34.90123, "longitud", -56.16453)
        );
        posicion.put("fueraDeTolerancia", fuera);
        return posicion;
    }

    private static Map<String, Object> evento(String tipo) {
        return evento(tipo, 1000);
    }

    private static Map<String, Object> evento(String tipo, Integer peso) {
        Map<String, Object> evento = new LinkedHashMap<>();
        evento.put("id", UUID.randomUUID().toString());
        evento.put("tipo", tipo);
        evento.put("timestamp", "2026-10-12T14:30:00Z");
        evento.put("guiaId", GUIA);
        evento.put("peso", peso);
        return evento;
    }
}
