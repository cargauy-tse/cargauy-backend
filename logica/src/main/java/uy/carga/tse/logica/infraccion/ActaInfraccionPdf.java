package uy.carga.tse.logica.infraccion;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Arma el acta de una infraccion en PDF: los datos del caso, la evidencia
 * registrada, el descargo y la resolucion. Escribe XHTML y lo convierte con
 * openhtmltopdf; los estilos estan en actas/acta-infraccion.css.
 * <p>
 * La evidencia es JSON libre segun el tipo, asi que se recorre de forma
 * generica: los valores sueltos van a una ficha y las listas a tablas (o a
 * bloques, si sus elementos tienen listas adentro). Las claves conocidas
 * tienen etiqueta y unidad; las demas se muestran con el nombre separado.
 * <p>
 * No es thread-safe (usa un DecimalFormat): una instancia por acta.
 */
final class ActaInfraccionPdf {

    // Tope de filas por tabla: un viaje sin guia puede traer miles de
    // posiciones y el acta se volveria ilegible (y lenta de generar)
    static final int MAXIMO_FILAS = 250;

    private static final ZoneId ZONA = InfraccionServicio.ZONA;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern(
        "dd/MM/yyyy"
    );
    private static final DateTimeFormatter FECHA_HORA =
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZONA);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern(
        "HH:mm"
    ).withZone(ZONA);
    private static final DateTimeFormatter FECHA_HORA_SEGUNDOS =
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZONA);

    private static final Pattern FECHA_ISO = Pattern.compile(
        "\\d{4}-\\d{2}-\\d{2}"
    );
    private static final Pattern INSTANTE_ISO = Pattern.compile(
        "\\d{4}-\\d{2}-\\d{2}T[\\d:.]+(Z|[+-]\\d{2}:\\d{2})"
    );
    private static final Pattern UUID_TEXTO = Pattern.compile(
        "[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}"
    );
    private static final Pattern CONSTANTE = Pattern.compile("[A-Z][A-Z_]+");
    private static final Pattern CAMEL_CASE = Pattern.compile(
        "(?<=[a-z0-9])(?=[A-Z])"
    );

    private static final String ESTILOS = leerEstilos();
    // El isotipo de carga.uy va embebido: openhtmltopdf no resuelve rutas del
    // classpath sin base URI, y en PNG porque no trae soporte de SVG
    private static final String ISOTIPO = leerIsotipo();

    private static final Map<TipoInfraccion, String> TIPOS = Map.of(
        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
        "Exceso de carga explícito",
        TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO,
        "Exceso de carga implícito",
        TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
        "Vehículo sin habilitación vigente",
        TipoInfraccion.VIAJE_SIN_GUIA,
        "Viaje sin guía",
        TipoInfraccion.DESVIO_DE_RUTA,
        "Desvío de ruta",
        TipoInfraccion.EVENTO_NO_NOTIFICADO,
        "Evento no notificado",
        TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE,
        "Secuencia de eventos imposible"
    );

    private static final Map<TipoInfraccion, String> DESCRIPCIONES = Map.of(
        TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
        "Un pesaje registrado por el Sistema de Balanzas superó el peso" +
            " máximo permitido para el vehículo (tara más capacidad de carga" +
            " declarada, con la tolerancia vigente).",
        TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO,
        "Según los eventos de carga y descarga notificados durante el viaje," +
            " la carga acumulada del vehículo superó su capacidad declarada" +
            " más la tolerancia vigente.",
        TipoInfraccion.VEHICULO_SIN_HABILITACION_VIGENTE,
        "El vehículo realizó un viaje sin contar con el Permiso Nacional de" +
            " Circulación o la Inspección Técnica Vehicular vigentes a la" +
            " fecha del viaje.",
        TipoInfraccion.VIAJE_SIN_GUIA,
        "El sistema de tracking registró actividad del vehículo en una fecha" +
            " en la que no tenía una guía de viaje válida.",
        TipoInfraccion.DESVIO_DE_RUTA,
        "Durante el viaje, posiciones registradas por el sistema de tracking" +
            " se apartaron de la ruta esperada de la guía más allá de la" +
            " tolerancia vigente.",
        TipoInfraccion.EVENTO_NO_NOTIFICADO,
        "Entre dos pesajes consecutivos del viaje el peso del vehículo" +
            " cambió más que la tolerancia, sin que se notificara una carga" +
            " o descarga que lo explique.",
        TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE,
        "Los eventos notificados durante el viaje registran una descarga" +
            " mayor a la carga que el vehículo llevaba en ese momento."
    );

    private static final Map<EstadoInfraccion, String> ESTADOS = Map.of(
        EstadoInfraccion.NOTIFICADA,
        "Notificada",
        EstadoInfraccion.EN_DESCARGO,
        "En descargo",
        EstadoInfraccion.CONFIRMADA,
        "Confirmada",
        EstadoInfraccion.DESESTIMADA,
        "Desestimada"
    );

    // Claves de la evidencia (ver ReglasAuditoriaViaje, AuditoriaPesaje y
    // AuditoriaTrackingJob)
    private static final Map<String, String> ETIQUETAS = Map.ofEntries(
        Map.entry("guiaId", "Guía"),
        Map.entry("fechaGuia", "Fecha de la guía"),
        Map.entry("matricula", "Matrícula"),
        Map.entry("fecha", "Fecha"),
        Map.entry("inicioViaje", "Inicio del viaje"),
        Map.entry("finViaje", "Fin del viaje"),
        Map.entry("fechaPesaje", "Fecha del pesaje"),
        Map.entry("pesoRegistrado", "Peso registrado"),
        Map.entry("balanza", "Balanza"),
        Map.entry("pesoVehiculo", "Tara del vehículo"),
        Map.entry("capacidad", "Capacidad de carga"),
        Map.entry("toleranciaKg", "Tolerancia"),
        Map.entry("toleranciaMetros", "Tolerancia"),
        Map.entry("pesoMaximoPermitido", "Peso máximo permitido"),
        Map.entry("cargaMaximaPermitida", "Carga máxima permitida"),
        Map.entry("cargaAcumulada", "Carga acumulada"),
        Map.entry("exceso", "Exceso"),
        Map.entry("diferencia", "Diferencia de peso"),
        Map.entry("pesajeAnterior", "Pesaje anterior"),
        Map.entry("pesajeSiguiente", "Pesaje siguiente"),
        Map.entry("cargaAntes", "Carga antes de la descarga"),
        Map.entry("pesoDescargado", "Peso descargado"),
        Map.entry("mayorDesvioMetros", "Mayor desvío"),
        Map.entry("posicionesFueraDeTolerancia", "Posiciones fuera de ruta"),
        Map.entry("posicionesAuditadas", "Posiciones auditadas"),
        Map.entry("cantidadEventosTracking", "Eventos de tracking"),
        Map.entry(
            "vencimientoPermisoNacionalDeCirculacion",
            "Vencimiento del PNC"
        ),
        Map.entry("permisoNacionalDeCirculacionVigente", "PNC vigente"),
        Map.entry(
            "vencimientoInspeccionTecnicaVehicular",
            "Vencimiento de la ITV"
        ),
        Map.entry("inspeccionTecnicaVehicularVigente", "ITV vigente"),
        Map.entry("eventos", "Eventos del viaje"),
        Map.entry("eventosTracking", "Posiciones registradas por el tracking"),
        Map.entry("inconsistencias", "Inconsistencias detectadas"),
        Map.entry("timestamp", "Fecha y hora"),
        Map.entry("tipo", "Tipo"),
        Map.entry("peso", "Peso"),
        Map.entry("ubicacion", "Ubicación (lat., long.)"),
        Map.entry("latitud", "Latitud"),
        Map.entry("longitud", "Longitud"),
        Map.entry("fueraDeTolerancia", "Fuera de ruta")
    );

    private static final Set<String> KILOS = Set.of(
        "pesoRegistrado",
        "pesoVehiculo",
        "capacidad",
        "toleranciaKg",
        "pesoMaximoPermitido",
        "cargaMaximaPermitida",
        "cargaAcumulada",
        "exceso",
        "diferencia",
        "cargaAntes",
        "pesoDescargado",
        "peso"
    );
    // Ademas de estas, las claves que terminan en Kg o Metros (ej.
    // toleranciaKg) llevan la unidad en el nombre
    private static final String SUFIJO_KILOS = "Kg";
    private static final String SUFIJO_METROS = "Metros";
    private static final Set<String> COORDENADAS = Set.of(
        "latitud",
        "longitud"
    );

    // Columnas que se repiten en cada fila de las tablas y no aportan (todas
    // son de la misma guia y vehiculo). Si la evidencia no las tiene sueltas,
    // las que valen lo mismo en todas las filas se pasan a la ficha
    private static final Set<String> OMITIDAS_EN_TABLAS = Set.of(
        "id",
        "guiaId",
        "fechaGuia",
        "matricula"
    );
    // Datos para dibujar en el mapa del frontoffice, ilegibles en el acta (la
    // ruta esperada del desvio va como Encoded Polyline)
    private static final Set<String> OMITIDAS_EN_ACTA = Set.of("rutaEsperada");
    // La tara no interviene en el exceso implicito (se compara la carga con
    // la capacidad)
    private static final Map<TipoInfraccion, Set<String>> OMITIDAS_POR_TIPO =
        Map.of(
            TipoInfraccion.EXCESO_DE_CARGA_IMPLICITO,
            Set.of("pesoVehiculo")
        );

    // Orden de los datos en la ficha de la evidencia, como el razonamiento
    // del frontoffice: primero el contexto (cuando, que viaje) y lo
    // registrado, despues los limites y al final cuanto se paso. Las claves
    // que no estan van al final
    private static final List<String> ORDEN = List.of(
        "fecha",
        "cantidadEventosTracking",
        "fechaPesaje",
        "pesoRegistrado",
        "balanza",
        "guiaId",
        "fechaGuia",
        "inicioViaje",
        "finViaje",
        "permisoNacionalDeCirculacionVigente",
        "vencimientoPermisoNacionalDeCirculacion",
        "inspeccionTecnicaVehicularVigente",
        "vencimientoInspeccionTecnicaVehicular",
        "pesajeAnterior",
        "pesajeSiguiente",
        "diferencia",
        "cargaAcumulada",
        "pesoVehiculo",
        "capacidad",
        "toleranciaKg",
        "pesoMaximoPermitido",
        "cargaMaximaPermitida",
        "exceso",
        "toleranciaMetros",
        "mayorDesvioMetros",
        "posicionesAuditadas",
        "posicionesFueraDeTolerancia"
    );

    private static final Map<String, String> TIPOS_EVENTO = Map.of(
        "INICIO",
        "Inicio",
        "CARGA",
        "Carga",
        "DESCARGA",
        "Descarga",
        "INCIDENTE",
        "Incidente",
        "FIN",
        "Fin"
    );
    private static final List<String> PROMOVIBLES = List.of(
        "matricula",
        "guiaId",
        "fechaGuia"
    );

    // Marca las filas que fundamentan la infraccion (ej. las posiciones fuera
    // de la ruta)
    private static final String CLAVE_ALERTA = "fueraDeTolerancia";

    private static final Map<String, String> ELEMENTOS = Map.of(
        "inconsistencias",
        "Inconsistencia"
    );

    private final DatosActaInfraccion datos;
    private final Instant emitida;
    private final StringBuilder html = new StringBuilder(32 * 1024);
    private final DecimalFormat decimal = new DecimalFormat(
        "#,##0.##",
        DecimalFormatSymbols.getInstance(Locale.of("es", "UY"))
    );

    private ActaInfraccionPdf(DatosActaInfraccion datos, Instant emitida) {
        this.datos = datos;
        this.emitida = emitida;
    }

    /** El acta en PDF, con la fecha de emision al pie. */
    static byte[] generar(DatosActaInfraccion datos, Instant emitida) {
        String xhtml = xhtml(datos, emitida);
        ByteArrayOutputStream salida = new ByteArrayOutputStream(64 * 1024);
        try {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.withHtmlContent(xhtml, null);
            builder.toStream(salida);
            builder.run();
        } catch (IOException e) {
            throw new UncheckedIOException(
                "No se pudo generar el acta de la infraccion " + datos.id(),
                e
            );
        }
        return salida.toByteArray();
    }

    /** El documento que se convierte a PDF; aparte para los tests. */
    static String xhtml(DatosActaInfraccion datos, Instant emitida) {
        return new ActaInfraccionPdf(datos, emitida).documento();
    }

    /** Numero corto del acta: los primeros 8 caracteres del id. */
    static String numero(UUID id) {
        return id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    static String nombreArchivo(UUID id) {
        return (
            "acta-infraccion-" + numero(id).toLowerCase(Locale.ROOT) + ".pdf"
        );
    }

    private String documento() {
        String numero = numero(datos.id());
        html.append("<html lang=\"es\"><head>");
        html.append("<meta charset=\"UTF-8\"/>");
        html.append("<title>Acta de infracción Nº ")
            .append(numero)
            .append("</title>");
        html.append(
            "<meta name=\"author\" content=\"Ministerio de Transporte y Obras" +
                " Públicas - carga.uy\"/>"
        );
        html.append("<meta name=\"subject\" content=\"")
            .append(escapar(TIPOS.get(datos.tipo())))
            .append("\"/>");
        html.append("<style>").append(ESTILOS).append("</style>");
        html.append("</head><body>");
        // El pie se declara antes del contenido para que salga desde la
        // primera pagina
        pie(numero);
        encabezado();
        titulo(numero);
        int seccion = 0;
        datosGenerales(++seccion);
        empresa(++seccion);
        vehiculo(++seccion);
        evidencia(++seccion);
        descargo(++seccion);
        resolucion(++seccion);
        cierre();
        html.append("</body></html>");
        return html.toString();
    }

    private void pie(String numero) {
        html.append("<div class=\"pie\"><table><tr><td>");
        html.append("Acta de infracción Nº ")
            .append(numero)
            .append(" · carga.uy · Dirección Nacional de Transporte");
        html.append("</td><td class=\"derecha\">Página ");
        html.append("<span class=\"pagina\"></span> de ");
        html.append("<span class=\"paginas\"></span></td></tr></table></div>");
    }

    private void encabezado() {
        html.append("<table class=\"encabezado\"><tr><td>");
        html.append("<div class=\"pais\">República Oriental del Uruguay</div>");
        html.append(
            "<div class=\"ministerio\">Ministerio de Transporte y Obras" +
                " Públicas</div>"
        );
        html.append(
            "<div class=\"direccion\">Dirección Nacional de Transporte</div>"
        );
        html.append("</td><td class=\"sistema\">");
        html.append("<table class=\"logo\"><tr><td class=\"isotipo\">");
        html.append("<img src=\"").append(ISOTIPO).append("\" alt=\"\"/>");
        html.append("</td><td>");
        html.append("<div class=\"marca\">carga<span>.</span>uy</div>");
        html.append(
            "<div class=\"bajada\">Fiscalización del transporte de" +
                " carga</div>"
        );
        html.append("</td></tr></table>");
        html.append("</td></tr></table>");
        html.append("<div class=\"sol\"></div><div class=\"franjas\">");
        for (int i = 0; i < 9; i++) {
            html.append(
                i % 2 == 0 ? "<div></div>" : "<div class=\"azul\"></div>"
            );
        }
        html.append("</div>");
    }

    private void titulo(String numero) {
        html.append("<table class=\"titulo\"><tr><td>");
        html.append("<h1>ACTA DE INFRACCIÓN</h1>");
        html.append("<div class=\"numero\">Nº ")
            .append(numero)
            .append(" · ")
            .append(escapar(TIPOS.get(datos.tipo())))
            .append("</div>");
        html.append("</td><td class=\"derecha\">");
        estado(datos.estado());
        html.append("<div class=\"emitida\">Emitida el ")
            .append(FECHA_HORA.format(emitida))
            .append("</div>");
        html.append("</td></tr></table>");
        html.append("<div class=\"resumen\">")
            .append(escapar(DESCRIPCIONES.get(datos.tipo())))
            .append("</div>");
    }

    private void estado(EstadoInfraccion estado) {
        html.append("<span class=\"estado estado-")
            .append(estado.name())
            .append("\">")
            .append(ESTADOS.get(estado))
            .append("</span>");
    }

    private void datosGenerales(int seccion) {
        seccion(seccion, "Datos de la infracción");
        ficha(
            List.of(
                new Campo("Tipo", escapar(TIPOS.get(datos.tipo()))),
                new Campo("Estado", escapar(ESTADOS.get(datos.estado()))),
                new Campo("Detectada", fechaHora(datos.creado())),
                new Campo(
                    "Plazo para el descargo",
                    datos.limiteDescargo() == null
                        ? "—"
                        : fechaHora(datos.limiteDescargo())
                ),
                Campo.ancho("Identificador del caso", mono(datos.id()))
            )
        );
    }

    private void empresa(int seccion) {
        seccion(seccion, "Empresa responsable");
        ficha(
            List.of(
                new Campo("Nombre", escapar(datos.empresaNombre())),
                new Campo("Número de empresa", escapar(datos.empresaNumero())),
                Campo.ancho(
                    "Razón social",
                    escapar(datos.empresaRazonSocial())
                ),
                Campo.ancho("Domicilio", escapar(datos.empresaDireccion()))
            )
        );
    }

    private void vehiculo(int seccion) {
        seccion(seccion, "Vehículo");
        if (datos.matricula() == null) {
            vacio("La infracción no está asociada a un vehículo.", null);
            return;
        }
        ficha(
            List.of(
                new Campo("Matrícula", escapar(datos.matricula())),
                new Campo("Marca", escapar(datos.vehiculoMarca())),
                Campo.ancho("Modelo", escapar(datos.vehiculoModelo()))
            )
        );
    }

    /**
     * La ficha con los datos de la evidencia, en el orden del razonamiento,
     * y abajo la explicacion de la infraccion con sus tablas de detalle. Si
     * a la evidencia (ej. una vieja) le falta algo para explicarla, las
     * listas se muestran de forma generica.
     */
    private void evidencia(int seccion) {
        seccion(seccion, "Evidencia registrada");
        Map<String, Object> evidencia =
            datos.evidencia() == null ? Map.of() : datos.evidencia();
        if (evidencia.isEmpty()) {
            vacio("No se registró evidencia para esta infracción.", null);
            return;
        }
        Set<String> omitidas = new LinkedHashSet<>(OMITIDAS_EN_ACTA);
        omitidas.addAll(OMITIDAS_POR_TIPO.getOrDefault(datos.tipo(), Set.of()));
        // La matricula ya esta en la seccion del vehiculo
        if (datos.matricula() != null) {
            omitidas.add("matricula");
        }
        // La fecha de la guia es la del inicio del viaje
        if (evidencia.containsKey("inicioViaje")) {
            omitidas.add("fechaGuia");
        }
        Map<String, Object> sueltos = new LinkedHashMap<>();
        Map<String, List<?>> listas = new LinkedHashMap<>();
        evidencia.forEach((clave, valor) -> {
            if (omitidas.contains(clave)) {
                return;
            }
            if (valor instanceof List<?> lista) {
                listas.put(clave, lista);
            } else {
                sueltos.put(clave, valor);
            }
        });
        for (String clave : PROMOVIBLES) {
            if (evidencia.containsKey(clave) || omitidas.contains(clave)) {
                continue;
            }
            listas
                .values()
                .stream()
                .map(lista -> valorComun(lista, clave))
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(valor -> sueltos.put(clave, valor));
        }
        // Postgres guarda el jsonb con las claves en otro orden (ej. el fin
        // del viaje antes del inicio): se ordenan segun el razonamiento
        List<String> claves = new ArrayList<>(sueltos.keySet());
        claves.sort(
            Comparator.comparingInt(clave -> {
                int posicion = ORDEN.indexOf(clave);
                return posicion < 0 ? ORDEN.size() : posicion;
            })
        );
        List<Campo> campos = new ArrayList<>();
        claves.forEach(clave -> campos.add(campo(clave, sueltos.get(clave))));
        ficha(campos);

        boolean explicada = switch (datos.tipo()) {
            case EXCESO_DE_CARGA_EXPLICITO -> excesoExplicito(evidencia);
            case EXCESO_DE_CARGA_IMPLICITO -> excesoImplicito(evidencia);
            case VEHICULO_SIN_HABILITACION_VIGENTE -> sinHabilitacion(
                evidencia
            );
            case VIAJE_SIN_GUIA -> viajeSinGuia(evidencia);
            case DESVIO_DE_RUTA -> desvioDeRuta(evidencia);
            case EVENTO_NO_NOTIFICADO -> eventoNoNotificado(evidencia);
            case SECUENCIA_DE_EVENTOS_IMPOSIBLE -> secuenciaImposible(
                evidencia
            );
        };
        if (!explicada) {
            listas.forEach(this::listaConTitulo);
        }
    }

    private void listaConTitulo(String clave, List<?> lista) {
        html.append("<h3>")
            .append(escapar(etiqueta(clave)))
            .append(" <span class=\"cantidad\">(")
            .append(lista.size())
            .append(")</span></h3>");
        lista(clave, lista);
    }

    // Explicacion de la evidencia segun el tipo, como en el frontoffice. Cada
    // una devuelve false, sin escribir nada, si le falta algun dato

    private boolean excesoExplicito(Map<String, Object> e) {
        String fechaPesaje = cadena(e.get("fechaPesaje"));
        BigDecimal registrado = decimalDe(e.get("pesoRegistrado"));
        BigDecimal tara = decimalDe(e.get("pesoVehiculo"));
        BigDecimal capacidad = decimalDe(e.get("capacidad"));
        BigDecimal tolerancia = decimalDe(e.get("toleranciaKg"));
        BigDecimal maximo = decimalDe(e.get("pesoMaximoPermitido"));
        String matricula = matricula(e);
        if (
            fechaPesaje == null ||
            registrado == null ||
            tara == null ||
            capacidad == null ||
            tolerancia == null ||
            maximo == null ||
            matricula == null
        ) {
            return false;
        }
        BigDecimal exceso = Objects.requireNonNullElse(
            decimalDe(e.get("exceso")),
            registrado.subtract(maximo)
        );
        explicacion(
            "El " +
                fecha(fechaPesaje) +
                " a las " +
                hora(fechaPesaje) +
                " se registró en un pesaje un peso de " +
                kg(registrado) +
                " para el vehículo de matrícula " +
                matricula +
                ". El vehículo pesa " +
                kg(tara) +
                " y tiene una capacidad de carga de " +
                kg(capacidad) +
                "; sumando la tolerancia de " +
                kg(tolerancia) +
                ", el peso máximo permitido es de " +
                kg(maximo) +
                ". El peso registrado superó ese máximo en " +
                kg(exceso) +
                "."
        );
        return true;
    }

    private boolean excesoImplicito(Map<String, Object> e) {
        String inicio = cadena(e.get("inicioViaje"));
        BigDecimal acumulada = decimalDe(e.get("cargaAcumulada"));
        BigDecimal capacidad = decimalDe(e.get("capacidad"));
        BigDecimal tolerancia = decimalDe(e.get("toleranciaKg"));
        BigDecimal maximo = decimalDe(e.get("cargaMaximaPermitida"));
        String matricula = matricula(e);
        if (
            inicio == null ||
            acumulada == null ||
            capacidad == null ||
            tolerancia == null ||
            maximo == null ||
            matricula == null
        ) {
            return false;
        }
        BigDecimal exceso = Objects.requireNonNullElse(
            decimalDe(e.get("exceso")),
            acumulada.subtract(maximo)
        );
        List<Movimiento> movimientos = movimientos(e.get("eventos"), true);
        StringBuilder texto = new StringBuilder()
            .append("Según los eventos de carga y descarga notificados")
            .append(" durante el viaje de la guía realizado el ")
            .append(fecha(inicio))
            .append(", el vehículo de matrícula ")
            .append(matricula)
            .append(" llegó a transportar ")
            .append(kg(acumulada))
            .append(". Su capacidad de carga es de ")
            .append(kg(capacidad))
            .append("; sumando la tolerancia de ")
            .append(kg(tolerancia))
            .append(", la carga máxima permitida es de ")
            .append(kg(maximo))
            .append(". La carga acumulada superó ese máximo en ")
            .append(kg(exceso))
            .append('.');
        // Las infracciones viejas no traen los eventos
        if (!movimientos.isEmpty()) {
            texto
                .append(" Para el cálculo se usaron los siguientes ")
                .append(movimientos.size())
                .append(" eventos, desde el inicio del viaje hasta el")
                .append(" momento de mayor carga; se resaltan los que dejan")
                .append(" la carga por encima del máximo permitido.");
        }
        explicacion(texto.toString());
        if (!movimientos.isEmpty()) {
            tablaMovimientos(
                movimientos,
                m -> m.acumulada().compareTo(maximo) > 0
            );
        }
        return true;
    }

    private boolean secuenciaImposible(Map<String, Object> e) {
        String inicio = cadena(e.get("inicioViaje"));
        String matricula = matricula(e);
        if (
            inicio == null ||
            matricula == null ||
            !(e.get("inconsistencias") instanceof List<?> lista) ||
            !lista.stream().allMatch(Map.class::isInstance)
        ) {
            return false;
        }
        List<Map<?, ?>> inconsistencias = lista
            .stream()
            .<Map<?, ?>>map(Map.class::cast)
            .toList();
        boolean varias = inconsistencias.size() > 1;
        String texto =
            "Durante el viaje de la guía realizado el " +
            fecha(inicio) +
            ", el vehículo de matrícula " +
            matricula +
            " notificó descargas de más carga de la que transportaba según" +
            " sus propios eventos de carga y descarga.";
        if (varias) {
            texto +=
                " Se detectaron " +
                inconsistencias.size() +
                " inconsistencias, que se detallan a continuación.";
        } else if (!inconsistencias.isEmpty()) {
            texto +=
                " Se detectó una inconsistencia, que se detalla a" +
                " continuación.";
        }
        explicacion(texto);
        for (int i = 0; i < inconsistencias.size(); i++) {
            Map<?, ?> inconsistencia = inconsistencias.get(i);
            // Cada inconsistencia arranca vacia: el backend sigue como si
            // se hubiera descargado todo
            List<Movimiento> movimientos = movimientos(
                inconsistencia.get("eventos"),
                false
            );
            BigDecimal descargado = decimalDe(
                inconsistencia.get("pesoDescargado")
            );
            BigDecimal antes = decimalDe(inconsistencia.get("cargaAntes"));
            if (varias) {
                html.append("<h3>Inconsistencia ")
                    .append(i + 1)
                    .append("</h3>");
            }
            StringBuilder detalle = new StringBuilder();
            if (descargado != null && antes != null) {
                detalle
                    .append("Se notificó una descarga de ")
                    .append(kg(descargado))
                    .append(" cuando el vehículo llevaba ")
                    .append(kg(antes))
                    .append(", es decir, ")
                    .append(kg(descargado.subtract(antes)))
                    .append(" más de lo cargado.");
            }
            if (!movimientos.isEmpty()) {
                detalle
                    .append(detalle.isEmpty() ? "" : " ")
                    .append("Eventos desde ")
                    .append(
                        i == 0
                            ? "el inicio del viaje"
                            : "la inconsistencia anterior"
                    )
                    .append(" hasta esa descarga:");
            }
            if (!detalle.isEmpty()) {
                html.append("<p>")
                    .append(escapar(detalle.toString()))
                    .append("</p>");
            }
            if (!movimientos.isEmpty()) {
                Movimiento ultimo = movimientos.getLast();
                tablaMovimientos(
                    movimientos,
                    m -> m == ultimo && m.acumulada().signum() < 0
                );
            }
            if (i < inconsistencias.size() - 1) {
                html.append(
                    "<p class=\"nota\">Para seguir el control se considera" +
                        " que el vehículo quedó vacío luego de esa" +
                        " descarga.</p>"
                );
            }
        }
        return true;
    }

    private boolean eventoNoNotificado(Map<String, Object> e) {
        String inicio = cadena(e.get("inicioViaje"));
        String matricula = matricula(e);
        BigDecimal tolerancia = decimalDe(e.get("toleranciaKg"));
        if (
            inicio == null ||
            matricula == null ||
            tolerancia == null ||
            !(e.get("pesajeAnterior") instanceof Map<?, ?> anterior) ||
            !(e.get("pesajeSiguiente") instanceof Map<?, ?> siguiente) ||
            cadena(anterior.get("fecha")) == null ||
            decimalDe(anterior.get("peso")) == null ||
            cadena(siguiente.get("fecha")) == null ||
            decimalDe(siguiente.get("peso")) == null
        ) {
            return false;
        }
        BigDecimal pesoAnterior = decimalDe(anterior.get("peso"));
        BigDecimal pesoSiguiente = decimalDe(siguiente.get("peso"));
        BigDecimal diferencia = Objects.requireNonNullElse(
            decimalDe(e.get("diferencia")),
            pesoSiguiente.subtract(pesoAnterior)
        );
        boolean aumento = diferencia.signum() > 0;
        List<Map<?, ?>> eventos =
            e.get("eventos") instanceof List<?> lista
                ? lista
                      .stream()
                      .filter(Map.class::isInstance)
                      .<Map<?, ?>>map(Map.class::cast)
                      .toList()
                : List.of();
        StringBuilder texto = new StringBuilder()
            .append("Durante el viaje de la guía realizado el ")
            .append(fecha(inicio))
            .append(", el vehículo de matrícula ")
            .append(matricula)
            .append(" pasó por dos pesajes consecutivos: en el primero, el ")
            .append(fechaHora(cadena(anterior.get("fecha"))))
            .append(", pesó ")
            .append(kg(pesoAnterior))
            .append(", y en el segundo, el ")
            .append(fechaHora(cadena(siguiente.get("fecha"))))
            .append(", pesó ")
            .append(kg(pesoSiguiente))
            .append(". Es decir que entre un pesaje y otro el vehículo ")
            .append(aumento ? "aumentó " : "disminuyó ")
            .append(kg(diferencia.abs()))
            .append(" de peso, lo que indica que se ")
            .append(aumento ? "cargó" : "descargó")
            .append(" mercadería. Como esa diferencia supera la tolerancia")
            .append(" de ")
            .append(kg(tolerancia))
            .append(", entre ambos pesajes debía notificarse un evento de ")
            .append(aumento ? "carga" : "descarga")
            .append(", pero no se notificó ninguno. ");
        if (eventos.isEmpty()) {
            texto.append("Entre ambos pesajes no se notificó ningún evento.");
        } else if (eventos.size() == 1) {
            texto.append(
                "En la siguiente tabla se muestran los dos pesajes y el" +
                    " único evento que sí se notificó entre ellos."
            );
        } else {
            texto
                .append("En la siguiente tabla se muestran los dos pesajes")
                .append(" y los ")
                .append(eventos.size())
                .append(" eventos que sí se notificaron entre ellos.");
        }
        explicacion(texto.toString());
        if (eventos.isEmpty()) {
            return true;
        }

        html.append("<table class=\"datos\"><thead><tr><th>Nº</th>");
        html.append("<th>Fecha y hora</th><th>Registro</th>");
        html.append("<th class=\"num\">Peso</th></tr></thead><tbody>");
        int fila = 0;
        filaPesaje(++fila, anterior);
        for (Map<?, ?> evento : eventos) {
            String tipo = cadena(evento.get("tipo"));
            BigDecimal peso = decimalDe(evento.get("peso"));
            String signo = "CARGA".equals(tipo)
                ? "+"
                : "DESCARGA".equals(tipo)
                  ? "-"
                  : "";
            html.append("<tr")
                .append(fila % 2 == 1 ? " class=\"par\"" : "")
                .append("><td>")
                .append(++fila)
                .append("</td><td>")
                .append(fechaHora(cadena(evento.get("timestamp"))))
                .append("</td><td>")
                .append(escapar(TIPOS_EVENTO.getOrDefault(tipo, tipo)))
                .append("</td><td class=\"num\">")
                .append(peso == null ? "—" : signo + kg(peso))
                .append("</td></tr>");
        }
        filaPesaje(++fila, siguiente);
        html.append("</tbody></table>");
        return true;
    }

    private void filaPesaje(int numero, Map<?, ?> pesaje) {
        html.append("<tr class=\"pesaje\"><td>")
            .append(numero)
            .append("</td><td>")
            .append(fechaHora(cadena(pesaje.get("fecha"))))
            .append("</td><td>Pesaje</td><td class=\"num\">")
            .append(kg(decimalDe(pesaje.get("peso"))))
            .append("</td></tr>");
    }

    private boolean desvioDeRuta(Map<String, Object> e) {
        String inicio = cadena(e.get("inicioViaje"));
        String matricula = matricula(e);
        if (inicio == null || matricula == null) {
            return false;
        }
        StringBuilder texto = new StringBuilder()
            .append("El vehículo de matrícula ")
            .append(matricula)
            .append(" se apartó de la ruta esperada durante el viaje de la")
            .append(" guía realizado el ")
            .append(fecha(inicio))
            .append(". La tolerancia permitida es de ")
            .append(valor("toleranciaMetros", e.get("toleranciaMetros")))
            .append(" y el mayor desvío registrado fue de ")
            .append(valor("mayorDesvioMetros", e.get("mayorDesvioMetros")))
            .append('.');
        Object auditadas = e.get("posicionesAuditadas");
        Object fuera = e.get("posicionesFueraDeTolerancia");
        if (auditadas != null && fuera != null) {
            texto
                .append(" Se auditaron ")
                .append(auditadas)
                .append(" posiciones del tracking, de las cuales ")
                .append(fuera)
                .append(" quedaron fuera de tolerancia.");
        }
        return posicionesExplicadas(
            e,
            texto,
            "En la siguiente tabla se listan las posiciones que registró el" +
                " tracking durante el viaje; se resaltan las que quedaron" +
                " fuera de tolerancia."
        );
    }

    private boolean viajeSinGuia(Map<String, Object> e) {
        String fecha = cadena(e.get("fecha"));
        String matricula = matricula(e);
        if (fecha == null || matricula == null) {
            return false;
        }
        StringBuilder texto = new StringBuilder()
            .append("El ")
            .append(fecha(fecha))
            .append(" se detectó actividad del vehículo de matrícula ")
            .append(matricula)
            .append(", que no tenía una guía para ese día. ")
            .append(eventosRegistrados(e))
            .append('.');
        return posicionesExplicadas(
            e,
            texto,
            "En la siguiente tabla se listan las posiciones que registró el" +
                " tracking ese día."
        );
    }

    private boolean sinHabilitacion(Map<String, Object> e) {
        String fecha = cadena(e.get("fecha"));
        String matricula = matricula(e);
        if (fecha == null || matricula == null) {
            return false;
        }
        StringBuilder texto = new StringBuilder()
            .append("El ")
            .append(fecha(fecha))
            .append(" el vehículo de matrícula ")
            .append(matricula)
            .append(" realizó un viaje sin habilitación vigente.");
        List<String> motivos = new ArrayList<>();
        motivo(
            e.get("permisoNacionalDeCirculacionVigente"),
            cadena(e.get("vencimientoPermisoNacionalDeCirculacion")),
            "el Permiso Nacional de Circulación había vencido el ",
            "el vehículo no tenía Permiso Nacional de Circulación"
        ).ifPresent(motivos::add);
        motivo(
            e.get("inspeccionTecnicaVehicularVigente"),
            cadena(e.get("vencimientoInspeccionTecnicaVehicular")),
            "la Inspección Técnica Vehicular había vencido el ",
            "el vehículo no tenía Inspección Técnica Vehicular"
        ).ifPresent(motivos::add);
        if (!motivos.isEmpty()) {
            texto
                .append(" Para esa fecha ")
                .append(String.join(" y ", motivos))
                .append('.');
        }
        if (
            e.get("eventosTracking") instanceof List<?> eventos &&
            !eventos.isEmpty()
        ) {
            texto.append(' ').append(eventosRegistrados(e)).append(" ese día.");
        }
        return posicionesExplicadas(
            e,
            texto,
            "En la siguiente tabla se listan las posiciones que registró el" +
                " tracking ese día."
        );
    }

    /** Por que el permiso no estaba vigente: vencido, o sin cargar. */
    private static Optional<String> motivo(
        Object vigente,
        String vencimiento,
        String vencido,
        String sinCargar
    ) {
        if (Boolean.TRUE.equals(vigente)) {
            return Optional.empty();
        }
        return Optional.of(
            vencimiento == null ? sinCargar : vencido + fecha(vencimiento)
        );
    }

    /**
     * La explicacion y, si las hay, la tabla de las posiciones del tracking
     * (en el frontoffice van en un mapa).
     */
    private boolean posicionesExplicadas(
        Map<String, Object> e,
        StringBuilder texto,
        String introduccion
    ) {
        // Las infracciones viejas no traen los eventos
        boolean hayPosiciones =
            e.get("eventosTracking") instanceof List<?> posiciones &&
            !posiciones.isEmpty();
        if (hayPosiciones) {
            texto.append(' ').append(introduccion);
        }
        explicacion(texto.toString());
        if (hayPosiciones) {
            listaConTitulo(
                "eventosTracking",
                (List<?>) e.get("eventosTracking")
            );
        }
        return true;
    }

    /** "Se registraron N eventos de tracking", sin el punto. */
    private static String eventosRegistrados(Map<String, Object> e) {
        long cantidad =
            e.get("cantidadEventosTracking") instanceof Number n
                ? n.longValue()
                : e.get("eventosTracking") instanceof List<?> eventos
                  ? eventos.size()
                  : 0;
        return cantidad == 1
            ? "Se registró 1 evento de tracking"
            : "Se registraron " + cantidad + " eventos de tracking";
    }

    private String matricula(Map<String, Object> e) {
        String matricula = cadena(e.get("matricula"));
        return matricula != null ? matricula : datos.matricula();
    }

    private void explicacion(String texto) {
        html.append("<div class=\"explicacion\">")
            .append(escapar(texto))
            .append("</div>");
    }

    /** Una carga o descarga con la carga acumulada luego de ella. */
    private record Movimiento(
        String timestamp,
        boolean carga,
        BigDecimal peso,
        BigDecimal acumulada
    ) {}

    /**
     * Las cargas y descargas con la carga acumulada tras cada una, como la
     * reconstruye ReglasAuditoriaViaje: empieza vacio. Con sinNegativa la
     * carga no baja de cero; sin ella, una descarga mayor a la carga la deja
     * negativa.
     */
    private static List<Movimiento> movimientos(
        Object eventos,
        boolean sinNegativa
    ) {
        List<Movimiento> movimientos = new ArrayList<>();
        if (!(eventos instanceof List<?> lista)) {
            return movimientos;
        }
        BigDecimal carga = BigDecimal.ZERO;
        for (Object elemento : lista) {
            if (!(elemento instanceof Map<?, ?> evento)) {
                continue;
            }
            String tipo = cadena(evento.get("tipo"));
            BigDecimal peso = decimalDe(evento.get("peso"));
            boolean esCarga = "CARGA".equals(tipo);
            if (peso == null || (!esCarga && !"DESCARGA".equals(tipo))) {
                continue;
            }
            carga = esCarga ? carga.add(peso) : carga.subtract(peso);
            if (sinNegativa) {
                carga = carga.max(BigDecimal.ZERO);
            }
            movimientos.add(
                new Movimiento(
                    cadena(evento.get("timestamp")),
                    esCarga,
                    peso,
                    carga
                )
            );
        }
        return movimientos;
    }

    /** Las cargas y descargas en orden; resalta las que marca resaltar. */
    private void tablaMovimientos(
        List<Movimiento> movimientos,
        Predicate<Movimiento> resaltar
    ) {
        html.append("<table class=\"datos\"><thead><tr><th>Nº</th>");
        html.append("<th>Fecha y hora</th><th>Evento</th>");
        html.append("<th class=\"num\">Peso</th>");
        html.append("<th class=\"num\">Carga acumulada</th>");
        html.append("</tr></thead><tbody>");
        for (int i = 0; i < movimientos.size(); i++) {
            Movimiento m = movimientos.get(i);
            html.append("<tr class=\"");
            if (resaltar.test(m)) {
                html.append("alerta");
            } else if (i % 2 == 1) {
                html.append("par");
            }
            BigDecimal acumulada = m.acumulada();
            html.append("\"><td>")
                .append(i + 1)
                .append("</td><td>")
                .append(fechaHora(m.timestamp()))
                .append("</td><td>")
                .append(m.carga() ? "Carga" : "Descarga")
                .append("</td><td class=\"num\">")
                .append(m.carga() ? "+" : "-")
                .append(kg(m.peso()))
                .append("</td><td class=\"num\">")
                .append(
                    acumulada.signum() < 0
                        ? "-" + kg(acumulada.negate())
                        : kg(acumulada)
                )
                .append("</td></tr>");
        }
        html.append("</tbody></table>");
    }

    /** Una lista de la evidencia: tabla, bloques o valores sueltos. */
    private void lista(String clave, List<?> lista) {
        if (lista.isEmpty()) {
            html.append("<p class=\"nota\">Sin registros.</p>");
            return;
        }
        if (!lista.stream().allMatch(Map.class::isInstance)) {
            List<String> valores = new ArrayList<>();
            lista.forEach(valor -> valores.add(valor(clave, valor)));
            html.append("<p>")
                .append(String.join(", ", valores))
                .append("</p>");
            return;
        }
        List<Map<?, ?>> filas = lista
            .stream()
            .<Map<?, ?>>map(Map.class::cast)
            .toList();
        boolean anidadas = filas
            .stream()
            .anyMatch(fila ->
                fila.values().stream().anyMatch(List.class::isInstance)
            );
        if (anidadas) {
            bloques(clave, filas);
        } else {
            tabla(filas);
        }
    }

    /** Un bloque por elemento, cuando los elementos tienen listas adentro. */
    private void bloques(String clave, List<Map<?, ?>> elementos) {
        String nombre = ELEMENTOS.getOrDefault(clave, "Registro");
        for (int i = 0; i < elementos.size(); i++) {
            html.append("<div class=\"bloque\"><h4>")
                .append(escapar(nombre))
                .append(' ')
                .append(i + 1)
                .append("</h4>");
            List<Campo> campos = new ArrayList<>();
            Map<String, List<?>> listas = new LinkedHashMap<>();
            elementos.get(i).forEach((k, valor) -> {
                String subclave = String.valueOf(k);
                if (valor instanceof List<?> lista) {
                    listas.put(subclave, lista);
                } else if (!OMITIDAS_EN_TABLAS.contains(subclave)) {
                    campos.add(campo(subclave, valor));
                }
            });
            ficha(campos);
            listas.forEach((subclave, lista) -> {
                html.append("<p class=\"nota\">")
                    .append(escapar(etiqueta(subclave)))
                    .append("</p>");
                lista(subclave, lista);
            });
            html.append("</div>");
        }
    }

    private void tabla(List<Map<?, ?>> filas) {
        Set<String> columnas = new LinkedHashSet<>();
        filas.forEach(fila ->
            fila.keySet().forEach(k -> columnas.add(String.valueOf(k)))
        );
        columnas.removeAll(OMITIDAS_EN_TABLAS);

        html.append("<table class=\"datos\"><thead><tr><th>Nº</th>");
        for (String columna : columnas) {
            html.append("<th>")
                .append(escapar(etiqueta(columna)))
                .append("</th>");
        }
        html.append("</tr></thead><tbody>");
        int mostradas = Math.min(filas.size(), MAXIMO_FILAS);
        for (int i = 0; i < mostradas; i++) {
            Map<?, ?> fila = filas.get(i);
            html.append("<tr class=\"");
            if (Boolean.TRUE.equals(fila.get(CLAVE_ALERTA))) {
                html.append("alerta");
            } else if (i % 2 == 1) {
                html.append("par");
            }
            html.append("\"><td>")
                .append(i + 1)
                .append("</td>");
            for (String columna : columnas) {
                Object valor = fila.get(columna);
                html.append(
                    valor instanceof Number ? "<td class=\"num\">" : "<td>"
                )
                    .append(valor(columna, valor))
                    .append("</td>");
            }
            html.append("</tr>");
        }
        html.append("</tbody></table>");
        if (mostradas < filas.size()) {
            html.append("<p class=\"nota\">Se muestran los primeros ")
                .append(mostradas)
                .append(" de ")
                .append(filas.size())
                .append(
                    " registros. El detalle completo puede consultarse en" +
                        " el sistema.</p>"
                );
        }
    }

    private void descargo(int seccion) {
        seccion(seccion, "Descargo de la empresa");
        if (datos.descargo() != null) {
            ficha(
                List.of(
                    Campo.ancho(
                        "Presentado",
                        fechaHora(datos.descargoPresentado())
                    )
                )
            );
            texto(datos.descargo());
            return;
        }
        Instant limite = datos.limiteDescargo();
        if (datos.estado().esFinal()) {
            vacio(
                "No se presentó descargo.",
                limite == null
                    ? "El caso se resolvió sin descargo de la empresa."
                    : "El caso se resolvió sin descargo de la empresa; el" +
                          " plazo para presentarlo venció el " +
                          fechaHora(limite) +
                          "."
            );
        } else if (limite == null) {
            vacio("Todavía no se presentó descargo.", null);
        } else if (emitida.isAfter(limite)) {
            vacio(
                "Todavía no se presentó descargo.",
                "El plazo para presentarlo venció el " + fechaHora(limite) + "."
            );
        } else {
            vacio(
                "Todavía no se presentó descargo.",
                "La empresa puede presentarlo hasta el " +
                    fechaHora(limite) +
                    "."
            );
        }
    }

    private void resolucion(int seccion) {
        seccion(seccion, "Resolución");
        if (datos.fundamentoResolucion() == null) {
            vacio(
                "Todavía no hay resolución.",
                datos.estado() == EstadoInfraccion.EN_DESCARGO
                    ? "El descargo de la empresa está a estudio de la" +
                          " Dirección Nacional de Transporte."
                    : "El caso podrá resolverse una vez presentado el" +
                          " descargo o vencido el plazo para hacerlo."
            );
            return;
        }
        // Con resolucion el estado es final y es la decision tomada
        html.append("<table class=\"ficha\"><tr>");
        html.append("<td class=\"etiqueta\">Decisión</td><td class=\"valor\">");
        estado(datos.estado());
        html.append("</td><td class=\"etiqueta\">Fecha</td>");
        html.append("<td class=\"valor\">")
            .append(fechaHora(datos.resuelta()))
            .append("</td></tr></table>");
        html.append("<h3>Fundamento</h3>");
        texto(datos.fundamentoResolucion());
    }

    private void cierre() {
        html.append("<div class=\"cierre\">");
        html.append("Documento generado automáticamente por carga.uy el ")
            .append(FECHA_HORA.format(emitida))
            .append(
                ". Refleja el estado del caso a esa fecha; para verificarlo," +
                    " consulte la infracción en el sistema con el" +
                    " identificador "
            )
            .append(datos.id())
            .append(
                ". Las fechas y horas se expresan en hora de Uruguay" +
                    " (UTC-3)."
            );
        html.append("</div>");
    }

    // Piezas

    private void seccion(int numero, String titulo) {
        html.append("<h2><span class=\"indice\">")
            .append(numero)
            .append(".</span>")
            .append(escapar(titulo))
            .append("</h2>");
    }

    /** Pares etiqueta / valor de a dos por fila; los anchos van solos. */
    private void ficha(List<Campo> campos) {
        if (campos.isEmpty()) {
            return;
        }
        html.append("<table class=\"ficha\">");
        boolean abierta = false;
        for (Campo campo : campos) {
            if (campo.ancho()) {
                if (abierta) {
                    html.append("<td></td><td></td></tr>");
                    abierta = false;
                }
                html.append("<tr><td class=\"etiqueta\">")
                    .append(escapar(campo.etiqueta()))
                    .append("</td><td class=\"valor-ancho\" colspan=\"3\">")
                    .append(campo.valor())
                    .append("</td></tr>");
                continue;
            }
            if (!abierta) {
                html.append("<tr>");
            }
            html.append("<td class=\"etiqueta\">")
                .append(escapar(campo.etiqueta()))
                .append("</td><td class=\"valor\">")
                .append(campo.valor())
                .append("</td>");
            if (abierta) {
                html.append("</tr>");
            }
            abierta = !abierta;
        }
        if (abierta) {
            html.append("<td></td><td></td></tr>");
        }
        html.append("</table>");
    }

    private void vacio(String mensaje, String aclaracion) {
        html.append("<div class=\"vacio\">").append(escapar(mensaje));
        if (aclaracion != null) {
            html.append("<div class=\"aclaracion\">")
                .append(escapar(aclaracion))
                .append("</div>");
        }
        html.append("</div>");
    }

    /** Texto libre (descargo, fundamento), respetando los saltos de linea. */
    private void texto(String texto) {
        html.append("<div class=\"texto\">")
            .append(escapar(texto).replace("\n", "<br/>"))
            .append("</div>");
    }

    /**
     * Los ids y los pesajes van a lo ancho: en media fila no entran en una
     * linea.
     */
    private Campo campo(String clave, Object valor) {
        boolean ancho =
            valor instanceof Map<?, ?> ||
            (valor instanceof String texto &&
                UUID_TEXTO.matcher(texto).matches());
        return new Campo(etiqueta(clave), valor(clave, valor), ancho);
    }

    // Formato de los valores de la evidencia, ya escapados

    private String valor(String clave, Object valor) {
        return switch (valor) {
            case null -> "—";
            case Boolean b -> b ? "Sí" : "No";
            case Number n -> numero(clave, n);
            case Map<?, ?> mapa -> mapa(mapa);
            case List<?> lista -> {
                List<String> valores = new ArrayList<>();
                lista.forEach(v -> valores.add(valor(clave, v)));
                yield String.join(", ", valores);
            }
            default -> legible(String.valueOf(valor));
        };
    }

    private String mapa(Map<?, ?> mapa) {
        if (
            mapa.get("latitud") instanceof Number latitud &&
            mapa.get("longitud") instanceof Number longitud
        ) {
            return coordenada(latitud) + ", " + coordenada(longitud);
        }
        if (
            mapa.get("peso") instanceof Number peso && mapa.containsKey("fecha")
        ) {
            return (
                numero("peso", peso) +
                " el " +
                fechaHora(cadena(mapa.get("fecha")))
            );
        }
        List<String> partes = new ArrayList<>();
        mapa.forEach((k, v) -> {
            String clave = String.valueOf(k);
            partes.add(escapar(etiqueta(clave)) + ": " + valor(clave, v));
        });
        return String.join(" · ", partes);
    }

    private String numero(String clave, Number numero) {
        if (COORDENADAS.contains(clave)) {
            return coordenada(numero);
        }
        String texto = decimal.format(new BigDecimal(numero.toString()));
        if (KILOS.contains(clave) || clave.endsWith(SUFIJO_KILOS)) {
            return texto + " kg";
        }
        if (clave.endsWith(SUFIJO_METROS)) {
            return texto + " m";
        }
        return texto;
    }

    private static String coordenada(Number numero) {
        return new BigDecimal(numero.toString())
            .setScale(6, RoundingMode.HALF_UP)
            .toPlainString();
    }

    /** Fechas e instantes ISO, ids y constantes (ej. CARGA) en legible. */
    private static String legible(String texto) {
        if (INSTANTE_ISO.matcher(texto).matches()) {
            try {
                return FECHA_HORA_SEGUNDOS.format(OffsetDateTime.parse(texto));
            } catch (DateTimeParseException e) {
                return escapar(texto);
            }
        }
        if (FECHA_ISO.matcher(texto).matches()) {
            try {
                return FECHA.format(LocalDate.parse(texto));
            } catch (DateTimeParseException e) {
                return escapar(texto);
            }
        }
        if (UUID_TEXTO.matcher(texto).matches()) {
            return "<span class=\"mono\">" + texto + "</span>";
        }
        if (CONSTANTE.matcher(texto).matches()) {
            String palabras = texto.replace('_', ' ').toLowerCase(Locale.ROOT);
            return (
                Character.toUpperCase(palabras.charAt(0)) +
                palabras.substring(1)
            );
        }
        return escapar(texto);
    }

    private static String fechaHora(Instant instante) {
        return instante == null ? "—" : FECHA_HORA.format(instante);
    }

    // Para los textos de la explicacion; devuelven texto sin escapar

    private static String cadena(Object valor) {
        return valor == null ? null : String.valueOf(valor);
    }

    private static BigDecimal decimalDe(Object valor) {
        return valor instanceof Number numero
            ? new BigDecimal(numero.toString())
            : null;
    }

    private String kg(BigDecimal kilos) {
        return kilos == null ? "—" : decimal.format(kilos) + " kg";
    }

    /** La fecha de un instante ISO (en hora de Uruguay) o de una fecha ISO. */
    private static String fecha(String iso) {
        try {
            return FECHA_ISO.matcher(iso).matches()
                ? FECHA.format(LocalDate.parse(iso))
                : FECHA.format(
                      OffsetDateTime.parse(iso).atZoneSameInstant(ZONA)
                  );
        } catch (DateTimeParseException e) {
            return iso;
        }
    }

    private static String hora(String iso) {
        try {
            return HORA.format(OffsetDateTime.parse(iso));
        } catch (DateTimeParseException e) {
            return "—";
        }
    }

    private static String fechaHora(String iso) {
        if (iso == null) {
            return "—";
        }
        try {
            return FECHA_HORA.format(OffsetDateTime.parse(iso));
        } catch (DateTimeParseException e) {
            return escapar(iso);
        }
    }

    private static String mono(UUID id) {
        return "<span class=\"mono\">" + id + "</span>";
    }

    private static String etiqueta(String clave) {
        String etiqueta = ETIQUETAS.get(clave);
        if (etiqueta != null) {
            return etiqueta;
        }
        // La unidad va con el valor (ej. distanciaMaximaMetros)
        String nombre = quitarSufijo(
            quitarSufijo(clave, SUFIJO_KILOS),
            SUFIJO_METROS
        );
        String palabras = String.join(
            " ",
            CAMEL_CASE.split(nombre)
        ).toLowerCase(Locale.ROOT);
        return palabras.isEmpty()
            ? clave
            : Character.toUpperCase(palabras.charAt(0)) + palabras.substring(1);
    }

    private static String quitarSufijo(String clave, String sufijo) {
        return clave.endsWith(sufijo) && clave.length() > sufijo.length()
            ? clave.substring(0, clave.length() - sufijo.length())
            : clave;
    }

    /** El valor si es el mismo (y no null) en todas las filas; si no, null. */
    private static Object valorComun(List<?> lista, String clave) {
        Object comun = null;
        for (Object elemento : lista) {
            if (!(elemento instanceof Map<?, ?> fila)) {
                return null;
            }
            Object valor = fila.get(clave);
            if (valor == null || (comun != null && !comun.equals(valor))) {
                return null;
            }
            comun = valor;
        }
        return comun;
    }

    /**
     * Escapa para XHTML y saca los caracteres de control, que el parser XML
     * rechaza (pueden venir en el texto libre del descargo).
     */
    static String escapar(String texto) {
        if (texto == null) {
            return "—";
        }
        StringBuilder escapado = new StringBuilder(texto.length() + 16);
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            switch (c) {
                case '&' -> escapado.append("&amp;");
                case '<' -> escapado.append("&lt;");
                case '>' -> escapado.append("&gt;");
                case '"' -> escapado.append("&quot;");
                case '\n', '\t' -> escapado.append(c);
                case '\r' -> {
                }
                default -> {
                    if (c >= 0x20) {
                        escapado.append(c);
                    }
                }
            }
        }
        return escapado.toString();
    }

    private static String leerEstilos() {
        try (
            InputStream estilos = ActaInfraccionPdf.class.getResourceAsStream(
                "/actas/acta-infraccion.css"
            )
        ) {
            return new String(estilos.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String leerIsotipo() {
        try (
            InputStream logo = ActaInfraccionPdf.class.getResourceAsStream(
                "/actas/logo-carga-uy.png"
            )
        ) {
            return (
                "data:image/png;base64," +
                Base64.getEncoder().encodeToString(logo.readAllBytes())
            );
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Un dato de una ficha; el valor ya viene escapado. */
    private record Campo(String etiqueta, String valor, boolean ancho) {
        Campo(String etiqueta, String valor) {
            this(etiqueta, valor, false);
        }

        static Campo ancho(String etiqueta, String valor) {
            return new Campo(etiqueta, valor, true);
        }
    }
}
