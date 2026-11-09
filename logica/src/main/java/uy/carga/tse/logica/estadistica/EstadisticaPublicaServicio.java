package uy.carga.tse.logica.estadistica;

import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptors;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.publico.EstadisticasPublicasDto;
import uy.carga.tse.datatypes.traza.InterceptorTraza;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;
import uy.carga.tse.entidades.enums.TipoInfraccion;

/**
 * Listados de informacion publica del frontoffice. Respeta la Ley 18.331
 * (R17): solo publica agregados con al menos {@link #UMBRAL_EMPRESAS} empresas
 * por celda (AC05) y ningun identificador. La supresion la hace
 * {@link TablaAgregada}.
 *
 * <p>Calcularlos recorre todos los viajes del periodo, asi que no se hace por
 * pedido: un timer los recalcula y cada pedido devuelve el ultimo resultado,
 * para que el costo no dependa de las visitas. Cada instancia guarda el suyo.
 */
@Singleton
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
@Interceptors(InterceptorTraza.class)
// El repositorio abre sus transacciones: asi un error capturado al recalcular
// no deja ninguna marcada para rollback
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class EstadisticaPublicaServicio
    implements EstadisticaPublicaServicioLocal
{

    private static final Logger log = LoggerFactory.getLogger(
        EstadisticaPublicaServicio.class
    );

    /** Umbral minimo de agregacion definido en AC05. */
    public static final int UMBRAL_EMPRESAS = 5;

    /** Meses de viajes e infracciones que se publican, contando el actual. */
    static final int MESES = 12;

    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    @Inject
    EstadisticaRepositorio repositorio;

    Clock reloj = Clock.systemUTC();

    private volatile EstadisticasPublicasDto ultima;

    @Override
    public EstadisticasPublicasDto obtener() {
        EstadisticasPublicasDto actual = ultima;
        return actual != null ? actual : calcularPrimeraVez();
    }

    // No persistente: si el servidor estaba caido, alcanza con la corrida
    // siguiente. Si falla se sigue sirviendo el resultado anterior, generadoEn
    // deja ver de cuando es.
    @Schedule(minute = "*/5", hour = "*", persistent = false)
    void recalcular() {
        try {
            ultima = calcular();
        } catch (RuntimeException e) {
            log.warn("No se pudieron recalcular las estadisticas publicas", e);
        }
    }

    // Antes de la primera corrida del timer: los pedidos simultaneos esperan
    // el mismo calculo en vez de repetirlo
    private synchronized EstadisticasPublicasDto calcularPrimeraVez() {
        if (ultima == null) {
            ultima = calcular();
        }
        return ultima;
    }

    private EstadisticasPublicasDto calcular() {
        Instant ahora = Instant.now(reloj);
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        YearMonth mesActual = YearMonth.from(hoy);
        LocalDate desde = mesActual.minusMonths(MESES - 1).atDay(1);

        TablaAgregada<Rubro> porRubro = new TablaAgregada<>(
            Arrays.asList(Rubro.values()),
            Rubro::name,
            true
        );
        for (FilaEmpresaPublica fila : repositorio.empresasActivas()) {
            porRubro.sumar(
                fila.rubro(),
                fila.empresaId(),
                fila.vehiculos() == null ? 0 : fila.vehiculos(),
                fila.capacidad()
            );
        }

        List<YearMonth> meses = new ArrayList<>();
        for (int i = MESES - 1; i >= 0; i--) {
            meses.add(mesActual.minusMonths(i));
        }
        TablaAgregada<YearMonth> porMes = new TablaAgregada<>(
            meses,
            YearMonth::toString,
            true
        );
        TablaAgregada<TipoCarga> porTipoCarga = new TablaAgregada<>(
            Arrays.asList(TipoCarga.values()),
            TipoCarga::name,
            true
        );
        for (FilaViajeMensualPublica fila : repositorio.viajesPorMes(
            EstadoGuia.FINALIZADA,
            desde,
            hoy
        )) {
            porMes.sumar(
                YearMonth.of(fila.anio(), fila.mes()),
                fila.empresaId(),
                fila.viajes() == null ? 0 : fila.viajes(),
                fila.peso()
            );
        }
        for (FilaViajeTipoCargaPublica fila : repositorio.viajesPorTipoCarga(
            EstadoGuia.FINALIZADA,
            desde,
            hoy
        )) {
            porTipoCarga.sumar(
                fila.tipoCarga(),
                fila.empresaId(),
                fila.viajes() == null ? 0 : fila.viajes(),
                fila.peso()
            );
        }

        TablaAgregada<TipoInfraccion> porTipoInfraccion = new TablaAgregada<>(
            Arrays.asList(TipoInfraccion.values()),
            TipoInfraccion::name,
            false
        );
        for (FilaInfraccionPublica fila : repositorio.infracciones(
            EstadoInfraccion.CONFIRMADA,
            desde.atStartOfDay(ZONA).toInstant()
        )) {
            porTipoInfraccion.sumar(
                fila.tipo(),
                fila.empresaId(),
                fila.cantidad() == null ? 0 : fila.cantidad(),
                null
            );
        }

        return new EstadisticasPublicasDto(
            UMBRAL_EMPRESAS,
            desde,
            hoy,
            ahora,
            porRubro.publicar(UMBRAL_EMPRESAS),
            porMes.publicar(UMBRAL_EMPRESAS),
            porTipoCarga.publicar(UMBRAL_EMPRESAS),
            porTipoInfraccion.publicar(UMBRAL_EMPRESAS)
        );
    }
}
