package uy.carga.tse.logica.pesaje;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.tarea.ResultadoAuditoriaPesajeDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.EjecucionTarea;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.EjecucionTareaRepositorio;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.infraccion.NuevaInfraccion;
import uy.carga.tse.logica.vehiculo.PesoVehiculo;
import uy.carga.tse.logica.vehiculo.VehiculoRepositorio;

/**
 * Caso de uso Auditar eventos de pesaje (3.4.6, diagrama 6.3.3): detecta
 * automaticamente el Exceso de carga explicito (DA010).
 * <p>
 * Corre todos los dias a las 03:00 (hora de Uruguay), si hay sistema de
 * balanzas configurado (ver {@link BalanzasConfig}); tambien se puede correr
 * a mano ({@link #ejecutar}, POST /tareas/auditoria-pesaje). Pide al Sistema de Balanzas los pesajes desde el dia de la ultima ejecucion
 * (menos {@link #DIAS_MARGEN}) hasta hoy, busca los vehiculos registrados y,
 * para cada vehiculo y dia, toma el pesaje de mayor peso. Si supera la tara
 * mas la capacidad declarada mas la tolerancia configurada, registra la
 * infraccion; {@link InfraccionServicioLocal#registrar} la notifica a la
 * empresa.
 * <p>
 * Idempotente (AC12): la clave del hecho es el vehiculo y el dia del pesaje,
 * asi que volver a auditar un dia (por el margen, una corrida fallida o dos
 * instancias) no genera otro caso. Un vehiculo tiene a lo sumo una infraccion
 * de este tipo por dia; la evidencia es el pesaje mas pesado que se conocia
 * al detectarla.
 * <p>
 * Si el Sistema de Balanzas no responde, la corrida se aborta sin mover la
 * ultima ejecucion: la siguiente vuelve a pedir el mismo rango (AC10).
 * Tampoco se mueve si fallo el registro de alguna infraccion.
 * <p>
 * La exclusion entre la corrida programada y la manual la da solo el
 * arriendo, por eso la concurrencia es BEAN: con el lock WRITE por defecto,
 * una llamada que llega durante una corrida esperaria a que termine y
 * despues correria otra vez, en lugar de ignorarse.
 */
@Singleton
@Startup
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
public class AuditoriaPesaje implements AuditoriaPesajeLocal {

    static final String TAREA = "AUDITORIA_PESAJE";

    // Los pesajes y sus dias son locales a Uruguay
    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    // Se vuelve a auditar el dia anterior al de la ultima corrida: cubre los
    // pesajes que la balanza informa con atraso (ej. justo despues de
    // medianoche)
    static final int DIAS_MARGEN = 1;

    // Si la instancia se cae a mitad de corrida, otra puede tomar la tarea
    // pasado este tiempo
    static final Duration ARRIENDO = Duration.ofMinutes(30);

    // Matriculas por consulta a la base (parametros del "in")
    static final int LOTE_MATRICULAS = 500;

    private static final Logger log = LoggerFactory.getLogger(
        AuditoriaPesaje.class
    );

    @Inject
    SistemaBalanzas balanzas;

    @Inject
    VehiculoRepositorio vehiculoRepositorio;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    EjecucionTareaRepositorio ejecucionRepositorio;

    @Inject
    InfraccionServicioLocal infraccionServicio;

    Clock reloj = Clock.systemUTC();

    BalanzasConfig config;

    /**
     * Resumen de una corrida.
     *
     * @param pesajes      pesajes recibidos del Sistema de Balanzas
     * @param sinVehiculo  matriculas pesadas que no son de ningun vehiculo
     *                     registrado (no se pueden auditar)
     * @param excesos      vehiculo-dia con exceso de carga: infracciones
     *                     registradas o que ya existian
     * @param errores      excesos cuya infraccion no se pudo registrar
     */
    public record Resultado(
        LocalDate desde,
        LocalDate hasta,
        int pesajes,
        int sinVehiculo,
        int excesos,
        int errores
    ) {}

    @PostConstruct
    void iniciar() {
        iniciar(System::getenv);
    }

    void iniciar(Function<String, String> entorno) {
        config = BalanzasConfig.fromLookup(entorno);
        if (!balanzas.configurado()) {
            log.info(
                "Auditoria de pesajes desactivada: no hay sistema de balanzas"
            );
        }
    }

    // No persistente: si el servidor estaba caido a esa hora, se audita en
    // la corrida siguiente (arranca desde la ultima ejecucion). Cada
    // instancia la tiene programada y el arriendo evita que corran dos a la
    // vez. Sin transaccion propia: cada infraccion se registra en la suya y
    // un error no deshace las demas. Nunca deja escapar una excepcion, para
    // que el contenedor no reintente la corrida fuera de programa
    @Schedule(hour = "3", timezone = "America/Montevideo", persistent = false)
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    void programado() {
        if (!balanzas.configurado()) {
            return;
        }
        try {
            auditar();
        } catch (RuntimeException e) {
            log.warn(
                "Auditoria de pesajes abortada, se reintenta en la proxima" +
                    " corrida: {}",
                e.getMessage(),
                e
            );
        }
    }

    // Sin transaccion propia, igual que la corrida programada: si no, el
    // arriendo no se veria desde otras instancias hasta el final
    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public ResultadoAuditoriaPesajeDto ejecutar() {
        if (!balanzas.configurado()) {
            throw new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "No hay sistema de balanzas configurado (BALANZAS_URL)"
            );
        }
        Resultado r = auditar().orElseThrow(() ->
            new ConflictoException(
                CodigoError.TAREA_EN_EJECUCION,
                "La auditoria de pesajes ya se esta ejecutando"
            )
        );
        return new ResultadoAuditoriaPesajeDto(
            r.desde(),
            r.hasta(),
            r.pesajes(),
            r.sinVehiculo(),
            r.excesos(),
            r.errores()
        );
    }

    /**
     * Corre una auditoria si ninguna otra corrida la esta ejecutando.
     *
     * @return el resumen; vacio si otra corrida tiene la tarea
     */
    Optional<Resultado> auditar() {
        Instant inicio = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        // Milisegundos: es el testigo para liberar el arriendo y tiene que
        // volver igual de la base
        Instant arriendo = inicio.plus(ARRIENDO).truncatedTo(ChronoUnit.MILLIS);
        if (ejecucionRepositorio.tomar(TAREA, inicio, arriendo) == 0) {
            if (ejecucionRepositorio.porNombre(TAREA).isEmpty()) {
                log.error(
                    "Falta la fila {} en ejecuciones_tareas (migracion V17)",
                    TAREA
                );
            } else {
                log.debug(
                    "Auditoria de pesajes: la esta corriendo otra instancia"
                );
            }
            return Optional.empty();
        }

        boolean completa = false;
        try {
            Resultado resultado = auditarDesde(inicio, ultimaEjecucion());
            completa = resultado.errores() == 0;
            log.info(
                "Auditoria de pesajes {} a {}: {} pesajes, {} excesos de" +
                    " carga, {} matriculas sin vehiculo, {} errores",
                resultado.desde(),
                resultado.hasta(),
                resultado.pesajes(),
                resultado.excesos(),
                resultado.sinVehiculo(),
                resultado.errores()
            );
            return Optional.of(resultado);
        } finally {
            if (completa) {
                ejecucionRepositorio.finalizar(TAREA, inicio, arriendo);
            } else {
                ejecucionRepositorio.liberar(TAREA, arriendo);
            }
        }
    }

    private Instant ultimaEjecucion() {
        return ejecucionRepositorio
            .porNombre(TAREA)
            .map(EjecucionTarea::getUltimaEjecucion)
            .orElse(null);
    }

    private Resultado auditarDesde(Instant inicio, Instant ultimaEjecucion) {
        LocalDate hasta = LocalDate.ofInstant(inicio, ZONA);
        LocalDate desde =
            ultimaEjecucion == null
                ? hasta.minusDays(config.diasIniciales())
                : LocalDate.ofInstant(ultimaEjecucion, ZONA).minusDays(
                      DIAS_MARGEN
                  );
        if (desde.isAfter(hasta)) {
            // Reloj atrasado respecto de la ultima corrida
            desde = hasta;
        }
        BigDecimal tolerancia = configuracionRepositorio
            .actual()
            .map(ConfiguracionSistema::getToleranciaExcesoCarga)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );

        List<Pesaje> pesajes = balanzas.pesajes(desde, hasta);
        Map<String, PesoVehiculo> vehiculos = vehiculos(pesajes);
        Map<String, Pesaje> mayores = mayorPorVehiculoYDia(pesajes);

        int sinVehiculo = 0;
        int excesos = 0;
        int errores = 0;
        Set<String> sinVehiculoVistas = new HashSet<>();
        for (Pesaje pesaje : mayores.values()) {
            String matricula = normalizar(pesaje.matricula());
            PesoVehiculo vehiculo = vehiculos.get(matricula);
            if (vehiculo == null) {
                if (sinVehiculoVistas.add(matricula)) {
                    sinVehiculo++;
                }
                continue;
            }
            BigDecimal maximo = pesoMaximoPermitido(vehiculo, tolerancia);
            if (pesaje.peso().compareTo(maximo) <= 0) {
                continue;
            }
            excesos++;
            try {
                infraccionServicio.registrar(
                    infraccion(pesaje, vehiculo, tolerancia, maximo)
                );
            } catch (RuntimeException e) {
                errores++;
                log.warn(
                    "No se pudo registrar el exceso de carga de {} ({})",
                    matricula,
                    pesaje.timestamp(),
                    e
                );
            }
        }
        return new Resultado(
            desde,
            hasta,
            pesajes.size(),
            sinVehiculo,
            excesos,
            errores
        );
    }

    /** Tara + capacidad + tolerancia, en kg. */
    static BigDecimal pesoMaximoPermitido(
        PesoVehiculo vehiculo,
        BigDecimal toleranciaKg
    ) {
        return vehiculo
            .peso()
            .add(vehiculo.capacidad())
            .add(toleranciaKg)
            .setScale(3, RoundingMode.HALF_UP);
    }

    /** Evidencia segun DA005: el pesaje, el vehiculo y la regla aplicada. */
    static NuevaInfraccion infraccion(
        Pesaje pesaje,
        PesoVehiculo vehiculo,
        BigDecimal tolerancia,
        BigDecimal maximo
    ) {
        LocalDate dia = LocalDate.ofInstant(pesaje.timestamp(), ZONA);
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("matricula", vehiculo.matricula());
        evidencia.put("fechaPesaje", pesaje.timestamp().toString());
        evidencia.put("pesoRegistrado", pesaje.peso());
        evidencia.put("pesoVehiculo", vehiculo.peso());
        evidencia.put("capacidad", vehiculo.capacidad());
        evidencia.put("toleranciaKg", tolerancia);
        evidencia.put("pesoMaximoPermitido", maximo);
        evidencia.put("exceso", pesaje.peso().subtract(maximo));
        return new NuevaInfraccion(
            TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
            vehiculo.empresaId(),
            vehiculo.id(),
            NuevaInfraccion.clave(
                TipoInfraccion.EXCESO_DE_CARGA_EXPLICITO,
                vehiculo.matricula(),
                dia
            ),
            evidencia
        );
    }

    /**
     * El pesaje mas pesado de cada vehiculo en cada dia. Ante empate, el
     * primero. En orden de matricula y dia, para que los logs sean estables.
     */
    static Map<String, Pesaje> mayorPorVehiculoYDia(List<Pesaje> pesajes) {
        Comparator<Pesaje> porPeso = Comparator.comparing(Pesaje::peso);
        Map<String, Pesaje> mayores = new TreeMap<>();
        for (Pesaje pesaje : pesajes) {
            String clave =
                normalizar(pesaje.matricula()) +
                ":" +
                LocalDate.ofInstant(pesaje.timestamp(), ZONA);
            mayores.merge(clave, pesaje, (actual, nuevo) ->
                porPeso.compare(nuevo, actual) > 0 ? nuevo : actual
            );
        }
        return mayores;
    }

    /** Vehiculos registrados con las matriculas pesadas, por matricula. */
    private Map<String, PesoVehiculo> vehiculos(List<Pesaje> pesajes) {
        List<String> matriculas = pesajes
            .stream()
            .map(p -> normalizar(p.matricula()))
            .distinct()
            .toList();
        Map<String, PesoVehiculo> vehiculos = new HashMap<>();
        for (int i = 0; i < matriculas.size(); i += LOTE_MATRICULAS) {
            List<String> lote = new ArrayList<>(
                matriculas.subList(
                    i,
                    Math.min(i + LOTE_MATRICULAS, matriculas.size())
                )
            );
            for (PesoVehiculo v : vehiculoRepositorio.pesosPorMatricula(lote)) {
                vehiculos.put(v.matricula(), v);
            }
        }
        return vehiculos;
    }

    // Las matriculas se guardan en mayusculas (ver VehiculoServicio)
    static String normalizar(String matricula) {
        return matricula.strip().toUpperCase(Locale.ROOT);
    }
}
