package uy.carga.tse.logica.infraccion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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

    @Test
    void explicaElExcesoImplicitoConLaCargaAcumulada() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("cargaAcumulada", 30000);
        evidencia.put("pesoVehiculo", 15000);
        evidencia.put("capacidad", 28000);
        evidencia.put("toleranciaKg", 500);
        evidencia.put("cargaMaximaPermitida", 28500);
        List<Object> eventos = new ArrayList<>();
        eventos.add(evento("CARGA", 20000));
        eventos.add("no es un evento");
        eventos.add(evento("INCIDENTE", 10));
        eventos.add(evento("CARGA", null));
        // Descarga de mas: la carga queda en cero, no negativa
        eventos.add(evento("DESCARGA", 25000));
        eventos.add(evento("CARGA", 30000));
        evidencia.put("eventos", eventos);

        String acta = xhtml(
            datos(TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO, evidencia)
        );

        assertTrue(
            acta.contains(
                "durante el viaje de la guía realizado el 12/10/2026, el" +
                    " vehículo de matrícula SAB1234 llegó a transportar" +
                    " 30.000 kg."
            )
        );
        assertTrue(acta.contains("la carga máxima permitida es de 28.500 kg"));
        assertTrue(acta.contains("superó ese máximo en 1.500 kg."));
        assertTrue(acta.contains("los siguientes 3 eventos"));
        // La tara no interviene en el exceso implicito
        assertFalse(acta.contains("Tara del vehículo"));
        assertTrue(acta.contains("<td class=\"num\">0 kg</td>"));
        assertTrue(acta.contains("<tr class=\"par\"><td>2</td>"));
        assertTrue(acta.contains("<tr class=\"alerta\"><td>3</td>"));
        assertFalse(acta.contains("Incidente"));
    }

    @Test
    void elExcesoImplicitoSinEventosUsaElExcesoRegistrado() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("cargaAcumulada", 30000);
        evidencia.put("capacidad", 28000);
        evidencia.put("toleranciaKg", 500);
        evidencia.put("cargaMaximaPermitida", 28500);
        evidencia.put("exceso", 2000);

        String acta = xhtml(
            datos(TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO, evidencia)
        );

        assertTrue(acta.contains("superó ese máximo en 2.000 kg."));
        assertFalse(acta.contains("Para el cálculo"));
        assertFalse(acta.contains("Carga acumulada</th>"));
    }

    @Test
    void elExcesoImplicitoSinLaCapacidadNoSeExplica() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("cargaAcumulada", 30000);
        evidencia.put("eventos", List.of(evento("CARGA", 30000)));

        String acta = xhtml(
            datos(TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO, evidencia)
        );

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("Eventos del viaje"));
    }

    @Test
    void elExcesoExplicitoConSoloLaFechaDelPesajeNoMuestraHora() {
        Map<String, Object> evidencia = exceso();
        evidencia.put("fechaPesaje", "2026-10-12");
        evidencia.put("pesoVehiculo", 15000);
        evidencia.put("toleranciaKg", 500);
        evidencia.put("pesoMaximoPermitido", 43500);
        evidencia.put("exceso", 7);

        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null)
        );

        assertTrue(acta.contains("El 12/10/2026 a las — se registró"));
        assertTrue(acta.contains("superó ese máximo en 7 kg."));
    }

    @Test
    void explicaLaFaltaDeHabilitacionConLosMotivos() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("matricula", "SAB1234");
        evidencia.put("fecha", "2026-10-12");
        evidencia.put("permisoNacionalDeCirculacionVigente", false);
        evidencia.put("vencimientoPermisoNacionalDeCirculacion", "2026-09-30");
        evidencia.put("inspeccionTecnicaVehicularVigente", false);
        evidencia.put(
            "eventosTracking",
            List.of(posicion(false), posicion(false))
        );

        String acta = xhtml(
            datos(TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE, evidencia)
        );

        assertTrue(
            acta.contains(
                "El 12/10/2026 el vehículo de matrícula SAB1234 realizó un" +
                    " viaje sin habilitación vigente. Para esa fecha el" +
                    " Permiso Nacional de Circulación había vencido el" +
                    " 30/09/2026 y el vehículo no tenía Inspección Técnica" +
                    " Vehicular. Se registraron 2 eventos de tracking ese" +
                    " día. En la siguiente tabla"
            )
        );
        assertTrue(acta.contains("PNC vigente"));
        assertTrue(acta.contains("<td class=\"valor\">No</td>"));
        assertTrue(acta.contains("Posiciones registradas por el tracking"));
    }

    @Test
    void sinHabilitacionConTodoVigenteNoDaMotivosNiPosiciones() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("fecha", "2026-10-12");
        evidencia.put("permisoNacionalDeCirculacionVigente", true);
        evidencia.put("inspeccionTecnicaVehicularVigente", true);
        evidencia.put("eventosTracking", List.of());

        String acta = xhtml(
            datos(TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE, evidencia)
        );

        assertTrue(acta.contains("realizó un viaje sin habilitación vigente."));
        assertFalse(acta.contains("Para esa fecha"));
        assertFalse(acta.contains("Se registr"));
        assertTrue(acta.contains("<td class=\"valor\">Sí</td>"));
    }

    @Test
    void sinHabilitacionSinFechaNoSeExplica() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("permisoNacionalDeCirculacionVigente", false);

        String acta = xhtml(
            datos(TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE, evidencia)
        );

        assertFalse(acta.contains("class=\"explicacion\""));
    }

    @Test
    void explicaElViajeSinGuiaConUnSoloEvento() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("fecha", "2026-10-12");
        evidencia.put("cantidadEventosTracking", 1);

        String acta = xhtml(datos(TipoInfraccion.VIAJE_SIN_GUIA, evidencia));

        assertTrue(
            acta.contains(
                "El 12/10/2026 se detectó actividad del vehículo de" +
                    " matrícula SAB1234, que no tenía una guía para ese día." +
                    " Se registró 1 evento de tracking."
            )
        );
        assertFalse(acta.contains("En la siguiente tabla"));
    }

    @Test
    void elViajeSinGuiaCuentaLasPosicionesSiNoHayCantidad() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("fecha", "2026-10-12");
        evidencia.put(
            "eventosTracking",
            List.of(posicion(false), posicion(false), posicion(false))
        );

        String acta = xhtml(datos(TipoInfraccion.VIAJE_SIN_GUIA, evidencia));

        assertTrue(acta.contains("Se registraron 3 eventos de tracking."));
        assertTrue(acta.contains("tracking ese día."));
    }

    @Test
    void elViajeSinGuiaSinEventosNiFechaValidaLaMuestraTalCual() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("fecha", "ayer");

        String acta = xhtml(datos(TipoInfraccion.VIAJE_SIN_GUIA, evidencia));

        assertTrue(acta.contains("El ayer se detectó actividad"));
        assertTrue(acta.contains("Se registraron 0 eventos de tracking."));
    }

    @Test
    void elViajeSinGuiaSinFechaNoSeExplica() {
        String acta = xhtml(
            datos(
                TipoInfraccion.VIAJE_SIN_GUIA,
                Map.of("cantidadEventosTracking", 4)
            )
        );

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("Eventos de tracking"));
    }

    @Test
    void explicaElDesvioDeRutaConLasPosicionesAuditadas() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("toleranciaMetros", 50);
        evidencia.put("mayorDesvioMetros", 1200);
        evidencia.put("posicionesAuditadas", 10);
        evidencia.put("posicionesFueraDeTolerancia", 3);
        evidencia.put("rutaEsperada", "_p~iF~ps|U_ulLnnqC");
        evidencia.put(
            "eventosTracking",
            List.of(posicion(false), posicion(true))
        );

        String acta = xhtml(datos(TipoInfraccion.DESVIO_DE_RUTA, evidencia));

        assertTrue(
            acta.contains(
                "El vehículo de matrícula SAB1234 se apartó de la ruta" +
                    " esperada durante el viaje de la guía realizado el" +
                    " 12/10/2026. La tolerancia permitida es de 50 m y el" +
                    " mayor desvío registrado fue de 1.200 m. Se auditaron 10" +
                    " posiciones del tracking, de las cuales 3 quedaron fuera" +
                    " de tolerancia. En la siguiente tabla"
            )
        );
        // La ruta esperada es para el mapa del frontoffice
        assertFalse(acta.contains("_p~iF"));
        assertTrue(acta.contains("<tr class=\"alerta\">"));
    }

    @Test
    void elDesvioSinConteosNiPosicionesSoloDaLosLimites() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("toleranciaMetros", 50);
        evidencia.put("posicionesAuditadas", 10);

        String acta = xhtml(datos(TipoInfraccion.DESVIO_DE_RUTA, evidencia));

        assertTrue(acta.contains("el mayor desvío registrado fue de —."));
        assertFalse(acta.contains("Se auditaron"));
        assertFalse(acta.contains("En la siguiente tabla"));
    }

    @Test
    void elDesvioSinInicioDelViajeNoSeExplica() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("toleranciaMetros", 50);
        evidencia.put("eventosTracking", List.of(posicion(true)));

        String acta = xhtml(datos(TipoInfraccion.DESVIO_DE_RUTA, evidencia));

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("Posiciones registradas por el tracking"));
    }

    @Test
    void explicaVariasInconsistenciasPorSeparado() {
        Map<String, Object> primera = new LinkedHashMap<>();
        primera.put("cargaAntes", 1000);
        primera.put("pesoDescargado", 3000);
        primera.put(
            "eventos",
            List.of(evento("CARGA", 1000), evento("DESCARGA", 3000))
        );
        Map<String, Object> segunda = new LinkedHashMap<>();
        segunda.put(
            "eventos",
            List.of(evento("CARGA", 500), evento("DESCARGA", 800))
        );
        Map<String, Object> evidencia = viaje();
        evidencia.put(
            "inconsistencias",
            List.of(primera, segunda, new LinkedHashMap<>())
        );

        String acta = xhtml(
            datos(TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE, evidencia)
        );

        assertTrue(
            acta.contains(
                "Se detectaron 3 inconsistencias, que se detallan a" +
                    " continuación."
            )
        );
        assertTrue(acta.contains("<h3>Inconsistencia 1</h3>"));
        assertTrue(acta.contains("<h3>Inconsistencia 3</h3>"));
        assertTrue(
            acta.contains(
                "<p>Eventos desde la inconsistencia anterior hasta esa" +
                    " descarga:</p>"
            )
        );
        assertTrue(acta.contains("<td class=\"num\">-300 kg</td>"));
        assertEquals(2, ocurrencias(acta, "quedó vacío luego de esa"));
    }

    @Test
    void laSecuenciaSinInconsistenciasSoloDaElContexto() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("inconsistencias", List.of());

        String acta = xhtml(
            datos(TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE, evidencia)
        );

        assertTrue(
            acta.contains(
                "según sus propios eventos de carga y descarga.</div>"
            )
        );
        assertFalse(acta.contains("Se detect"));
    }

    @Test
    void laSecuenciaConInconsistenciasIlegiblesNoSeExplica() {
        Map<String, Object> evidencia = viaje();
        evidencia.put("inconsistencias", List.of("CARGA_SIN_DESCARGA"));

        String acta = xhtml(
            datos(TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE, evidencia)
        );

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("<p>Carga sin descarga</p>"));
    }

    @Test
    void explicaUnaDescargaNoNotificadaSinEventos() {
        Map<String, Object> evidencia = viaje();
        evidencia.put(
            "pesajeAnterior",
            Map.of("fecha", "2026-10-12T13:00:00Z", "peso", 25000)
        );
        evidencia.put(
            "pesajeSiguiente",
            Map.of("fecha", "2026-10-12T16:00:00Z", "peso", 20000)
        );
        evidencia.put("toleranciaKg", 500);

        String acta = xhtml(
            datos(TipoInfraccion.EVENTO_NO_NOTIFICADO, evidencia)
        );

        assertTrue(
            acta.contains(
                "disminuyó 5.000 kg de peso, lo que indica que se descargó" +
                    " mercadería."
            )
        );
        assertTrue(acta.contains("debía notificarse un evento de descarga"));
        assertTrue(
            acta.contains("Entre ambos pesajes no se notificó ningún evento.")
        );
        assertFalse(acta.contains("<td>Pesaje</td>"));
    }

    @Test
    void elEventoNoNotificadoListaVariosEventosConSuSigno() {
        Map<String, Object> evidencia = viaje();
        evidencia.put(
            "pesajeAnterior",
            Map.of("fecha", "2026-10-12T13:00:00Z", "peso", 20000)
        );
        evidencia.put(
            "pesajeSiguiente",
            Map.of("fecha", "2026-10-12T16:00:00Z", "peso", 25000)
        );
        evidencia.put("toleranciaKg", 500);
        Map<String, Object> raro = new LinkedHashMap<>();
        raro.put("tipo", "OTRO");
        raro.put("timestamp", "sin hora");
        raro.put("peso", 7);
        List<Object> eventos = new ArrayList<>();
        eventos.add(evento("CARGA", 1000));
        eventos.add(evento("DESCARGA", 500));
        eventos.add(evento("INCIDENTE", null));
        eventos.add("no es un evento");
        eventos.add(raro);
        evidencia.put("eventos", eventos);

        String acta = xhtml(
            datos(TipoInfraccion.EVENTO_NO_NOTIFICADO, evidencia)
        );

        assertTrue(
            acta.contains("y los 4 eventos que sí se notificaron entre ellos.")
        );
        assertTrue(acta.contains("<td class=\"num\">+1.000 kg</td>"));
        assertTrue(acta.contains("<td class=\"num\">-500 kg</td>"));
        assertTrue(acta.contains("<td class=\"num\">—</td>"));
        assertTrue(acta.contains("<td>sin hora</td><td>OTRO</td>"));
        assertTrue(acta.contains("<td class=\"num\">7 kg</td>"));
    }

    @Test
    void elEventoNoNotificadoSinElSegundoPesajeNoSeExplica() {
        Map<String, Object> evidencia = viaje();
        evidencia.put(
            "pesajeAnterior",
            Map.of("fecha", "2026-10-12T13:00:00Z", "peso", 20000)
        );
        evidencia.put("toleranciaKg", 500);

        String acta = xhtml(
            datos(TipoInfraccion.EVENTO_NO_NOTIFICADO, evidencia)
        );

        assertFalse(acta.contains("class=\"explicacion\""));
        assertTrue(acta.contains("20.000 kg el 12/10/2026 10:00"));
    }

    @Test
    void sinPlazoNiDescargoUnCasoResueltoLoAclara() {
        String acta = xhtml(
            conLimite(
                datos(EstadoInfraccion.CONFIRMADA, exceso(), null, "Vencio"),
                null
            )
        );

        assertTrue(
            acta.contains("El caso se resolvió sin descargo de la empresa.")
        );
        assertFalse(acta.contains("venció el"));
        // El plazo en los datos generales
        assertTrue(acta.contains("<td class=\"valor\">—</td>"));
    }

    @Test
    void unCasoResueltoConPlazoIndicaCuandoVencio() {
        String acta = xhtml(
            datos(EstadoInfraccion.DESESTIMADA, exceso(), null, "Sin pruebas")
        );

        assertTrue(
            acta.contains(
                "el plazo para presentarlo venció el 17/10/2026 12:00."
            )
        );
    }

    @Test
    void sinPlazoUnCasoAbiertoNoDaAclaracion() {
        String acta = xhtml(
            conLimite(
                datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null),
                null
            )
        );

        assertTrue(
            acta.contains(
                "<div class=\"vacio\">Todavía no se presentó descargo.</div>"
            )
        );
    }

    @Test
    void unPlazoVencidoSinDescargoLoIndica() {
        String acta = ActaInfraccionPdf.xhtml(
            datos(EstadoInfraccion.NOTIFICADA, exceso(), null, null),
            LIMITE.plusSeconds(1)
        );

        assertTrue(
            acta.contains(
                "El plazo para presentarlo venció el 17/10/2026 12:00."
            )
        );
        assertFalse(acta.contains("La empresa puede presentarlo"));
    }

    @Test
    void conElDescargoPresentadoLaResolucionEstaAEstudio() {
        String acta = xhtml(
            datos(EstadoInfraccion.EN_DESCARGO, exceso(), "Descargo", null)
        );

        assertTrue(acta.contains("está a estudio de la Dirección Nacional"));
    }

    @Test
    void sinEvidenciaLoIndica() {
        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, null, null, null)
        );

        assertTrue(acta.contains("No se registró evidencia"));
    }

    @Test
    void formateaCadaTipoDeValorDeLaEvidencia() {
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("pesoRegistrado", 100);
        // A lo ancho: cierra la fila que dejo abierta el peso
        evidencia.put("guiaId", GUIA);
        evidencia.put("habilitado", true);
        evidencia.put("nulo", null);
        evidencia.put("estadoGuia", "EN_CURSO");
        evidencia.put("dia", "2026-10-12");
        evidencia.put("diaInvalido", "2026-13-45");
        evidencia.put("momentoInvalido", "2026-13-45T99:99Z");
        evidencia.put("observacion", "dijo \"no\"\r\tfin");
        evidencia.put("cantidad", new BigDecimal("1234.5"));
        evidencia.put("", "sin nombre");
        evidencia.put("zona", Map.of("departamento", "Salto"));
        evidencia.put(
            "pesajeControl",
            Map.of("fecha", "2026-10-12T14:30:00Z", "peso", 20000)
        );
        evidencia.put("vacios", List.of());
        evidencia.put("valores", List.of("CARGA", 5));
        evidencia.put("anidados", List.of(List.of(1, 2), List.of(3)));

        String acta = xhtml(
            datos(EstadoInfraccion.NOTIFICADA, evidencia, null, null)
        );

        assertTrue(
            acta.contains(
                "<td></td><td></td></tr><tr><td class=\"etiqueta\">Guía</td>"
            )
        );
        assertTrue(acta.contains("<span class=\"mono\">" + GUIA + "</span>"));
        assertTrue(acta.contains("<td class=\"valor\">Sí</td>"));
        assertTrue(acta.contains("<td class=\"valor\">—</td>"));
        assertTrue(acta.contains("En curso"));
        assertTrue(acta.contains("<td class=\"valor\">12/10/2026</td>"));
        assertTrue(acta.contains("2026-13-45<"));
        assertTrue(acta.contains("2026-13-45T99:99Z"));
        assertTrue(acta.contains("dijo &quot;no&quot;\tfin"));
        assertTrue(acta.contains("1.234,5<"));
        assertTrue(acta.contains("<td class=\"etiqueta\"></td>"));
        assertTrue(acta.contains("Departamento: Salto"));
        assertTrue(acta.contains("20.000 kg el 12/10/2026 11:30"));
        assertTrue(acta.contains("<p class=\"nota\">Sin registros.</p>"));
        assertTrue(acta.contains("<p>Carga, 5</p>"));
        assertTrue(acta.contains("<p>1, 2, 3</p>"));
    }

    @Test
    void pasaALaFichaSoloLoQueEsComunATodasLasFilas() {
        Map<String, Object> primera = new LinkedHashMap<>();
        primera.put("matricula", "SAB1234");
        primera.put("fechaGuia", "2026-10-12");
        primera.put("latitud", -34.5);
        primera.put("longitud", -56.1);
        Map<String, Object> segunda = new LinkedHashMap<>(primera);
        segunda.put("matricula", "OTRA999");
        segunda.put("latitud", -34.6);
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("posiciones", List.of(primera, segunda));
        evidencia.put("mezcla", List.of("x", primera));

        String acta = xhtml(sinVehiculo(evidencia));

        String ficha = seccionEvidencia(acta).substring(
            0,
            seccionEvidencia(acta).indexOf("<h3>")
        );
        assertTrue(ficha.contains("Fecha de la guía"));
        assertFalse(ficha.contains("Matrícula"));
        // Las coordenadas con seis decimales y la segunda fila alternada
        assertTrue(acta.contains("<td class=\"num\">-34.500000</td>"));
        assertTrue(acta.contains("<tr class=\"par\"><td>2</td>"));
    }

    // ---- ayudas ----

    private static int ocurrencias(String texto, String buscado) {
        int cantidad = 0;
        for (
            int i = texto.indexOf(buscado);
            i >= 0;
            i = texto.indexOf(buscado, i + 1)
        ) {
            cantidad++;
        }
        return cantidad;
    }

    private static DatosActaInfraccion sinVehiculo(
        Map<String, Object> evidencia
    ) {
        return new DatosActaInfraccion(
            ID,
            TipoInfraccion.VIAJE_SIN_GUIA,
            EstadoInfraccion.NOTIFICADA,
            evidencia,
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
    }

    private static DatosActaInfraccion conLimite(
        DatosActaInfraccion d,
        Instant limite
    ) {
        return new DatosActaInfraccion(
            d.id(),
            d.tipo(),
            d.estado(),
            d.evidencia(),
            d.creado(),
            limite,
            d.empresaId(),
            d.empresaNombre(),
            d.empresaRazonSocial(),
            d.empresaNumero(),
            d.empresaDireccion(),
            d.matricula(),
            d.vehiculoMarca(),
            d.vehiculoModelo(),
            d.descargo(),
            d.descargoPresentado(),
            d.fundamentoResolucion(),
            d.resuelta()
        );
    }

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
