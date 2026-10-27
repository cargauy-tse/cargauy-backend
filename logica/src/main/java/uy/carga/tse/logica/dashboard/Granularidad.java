package uy.carga.tse.logica.dashboard;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/**
 * Intervalo en que se agrupan los viajes del dashboard. Se elige segun el
 * largo del periodo para que la serie no tenga ni una sola barra ni cientos.
 */
public enum Granularidad {
    // Hasta un mes: un punto por dia
    DIA("day"),
    // Hasta seis meses: semanas de lunes a domingo (como date_trunc)
    SEMANA("week"),
    MES("month");

    static final long MAXIMO_DIAS_DIA = 31;
    static final long MAXIMO_DIAS_SEMANA = 183;

    // Unidad de date_trunc de PostgreSQL. Se escribe en la consulta (no es un
    // parametro): sale de este enum, nunca del usuario
    private final String unidadSql;

    Granularidad(String unidadSql) {
        this.unidadSql = unidadSql;
    }

    String unidadSql() {
        return unidadSql;
    }

    /** La que corresponde a un periodo de desde a hasta, inclusive. */
    public static Granularidad para(LocalDate desde, LocalDate hasta) {
        long dias = ChronoUnit.DAYS.between(desde, hasta) + 1;
        if (dias <= MAXIMO_DIAS_DIA) {
            return DIA;
        }
        return dias <= MAXIMO_DIAS_SEMANA ? SEMANA : MES;
    }

    /** Primer dia del intervalo que contiene la fecha. */
    public LocalDate inicio(LocalDate fecha) {
        return switch (this) {
            case DIA -> fecha;
            case SEMANA -> fecha.with(
                TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
            );
            case MES -> fecha.withDayOfMonth(1);
        };
    }

    /** Primer dia del intervalo siguiente. */
    public LocalDate siguiente(LocalDate inicio) {
        return switch (this) {
            case DIA -> inicio.plusDays(1);
            case SEMANA -> inicio.plusWeeks(1);
            case MES -> inicio.plusMonths(1);
        };
    }
}
