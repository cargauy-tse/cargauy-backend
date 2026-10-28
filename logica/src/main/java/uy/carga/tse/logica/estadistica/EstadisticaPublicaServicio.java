package uy.carga.tse.logica.estadistica;

import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uy.carga.tse.datatypes.publico.EstadisticasPublicasDto;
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
 */
@Stateless
public class EstadisticaPublicaServicio
    implements EstadisticaPublicaServicioLocal
{

    /** Umbral minimo de agregacion definido en AC05. */
    public static final int UMBRAL_EMPRESAS = 5;

    /** Meses de viajes e infracciones que se publican, contando el actual. */
    static final int MESES = 12;

    static final ZoneId ZONA = ZoneId.of("America/Montevideo");

    /** Claves de la tabla de empresas por permiso. */
    static final List<String> ESTADOS_PERMISO = List.of(
        "VIGENTE",
        "VENCIDO",
        "SIN_PERMISO"
    );

    @Inject
    EstadisticaRepositorio repositorio;

    Clock reloj = Clock.systemUTC();

    @Override
    public EstadisticasPublicasDto obtener() {
        Instant ahora = Instant.now(reloj);
        LocalDate hoy = LocalDate.ofInstant(ahora, ZONA);
        YearMonth mesActual = YearMonth.from(hoy);
        LocalDate desde = mesActual.minusMonths(MESES - 1).atDay(1);

        TablaAgregada<Rubro> porRubro = new TablaAgregada<>(
            Arrays.asList(Rubro.values()),
            Rubro::name,
            true
        );
        TablaAgregada<String> porPermiso = new TablaAgregada<>(
            ESTADOS_PERMISO,
            estado -> estado,
            false
        );
        for (FilaEmpresaPublica fila : repositorio.empresasActivas()) {
            porRubro.sumar(
                fila.rubro(),
                fila.empresaId(),
                fila.vehiculos() == null ? 0 : fila.vehiculos(),
                fila.capacidad()
            );
            porPermiso.sumar(
                estadoPermiso(fila.vencimientoPermiso(), hoy),
                fila.empresaId(),
                1,
                null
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
        for (FilaViajePublica fila : repositorio.viajes(
            EstadoGuia.FINALIZADA,
            desde,
            hoy
        )) {
            long viajes = fila.viajes() == null ? 0 : fila.viajes();
            porMes.sumar(
                YearMonth.from(fila.fecha()),
                fila.empresaId(),
                viajes,
                fila.peso()
            );
            porTipoCarga.sumar(
                fila.tipoCarga(),
                fila.empresaId(),
                viajes,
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
            porPermiso.publicar(UMBRAL_EMPRESAS),
            porMes.publicar(UMBRAL_EMPRESAS),
            porTipoCarga.publicar(UMBRAL_EMPRESAS),
            porTipoInfraccion.publicar(UMBRAL_EMPRESAS)
        );
    }

    /** El permiso vale hasta el dia de vencimiento inclusive. */
    static String estadoPermiso(LocalDate vencimiento, LocalDate hoy) {
        if (vencimiento == null) {
            return "SIN_PERMISO";
        }
        return vencimiento.isBefore(hoy) ? "VENCIDO" : "VIGENTE";
    }
}
