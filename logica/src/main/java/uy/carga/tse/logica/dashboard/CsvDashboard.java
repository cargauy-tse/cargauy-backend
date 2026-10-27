package uy.carga.tse.logica.dashboard;

import java.math.BigDecimal;
import java.util.Locale;
import uy.carga.tse.datatypes.dashboard.DashboardDto;
import uy.carga.tse.datatypes.dashboard.FiltrosDashboardDto;
import uy.carga.tse.datatypes.dashboard.InfraccionesTipoDto;
import uy.carga.tse.datatypes.dashboard.ResumenInfraccionesDto;
import uy.carga.tse.datatypes.dashboard.ViajesPeriodoDto;
import uy.carga.tse.datatypes.dashboard.VolumenRubroDto;
import uy.carga.tse.datatypes.dashboard.ZonaDto;

/**
 * Exportacion del dashboard a CSV (CU 32), en formato "largo": una fila por
 * valor con las columnas seccion, clave, indicador y valor. Asi todo entra en
 * una sola tabla y se puede filtrar o pivotear en una planilla.
 * <p>
 * Separador ";" y BOM UTF-8, para que Excel en espanol lo abra con las
 * columnas separadas y los tildes bien. Los numeros van con punto decimal.
 */
final class CsvDashboard {

    static final String BOM = "﻿";
    static final String SEPARADOR = ";";
    static final String FIN_LINEA = "\r\n";

    private CsvDashboard() {}

    static String generar(DashboardDto d) {
        StringBuilder csv = new StringBuilder(BOM);
        fila(csv, "seccion", "clave", "indicador", "valor");

        FiltrosDashboardDto f = d.filtros();
        fila(csv, "filtros", "", "desde", f.desde().toString());
        fila(csv, "filtros", "", "hasta", f.hasta().toString());
        fila(
            csv,
            "filtros",
            "",
            "tipos_carga",
            f.tiposCarga().isEmpty()
                ? "TODOS"
                : String.join("|", f.tiposCarga())
        );
        fila(csv, "filtros", "", "zona_origen", zona(f.zonaOrigen()));
        fila(csv, "filtros", "", "zona_destino", zona(f.zonaDestino()));
        fila(csv, "filtros", "", "generado", d.generado().toString());

        String fecha = d.fechaHabilitacion().toString();
        fila(csv, "empresas", fecha, "registradas", d.empresas().registrados());
        fila(csv, "empresas", fecha, "habilitadas", d.empresas().habilitados());
        fila(
            csv,
            "vehiculos",
            fecha,
            "registrados",
            d.vehiculos().registrados()
        );
        fila(
            csv,
            "vehiculos",
            fecha,
            "habilitados",
            d.vehiculos().habilitados()
        );

        String seccionViajes =
            "viajes_por_" + d.granularidad().toLowerCase(Locale.ROOT);
        for (ViajesPeriodoDto p : d.viajesPorPeriodo()) {
            String clave = p.desde() + " a " + p.hasta();
            fila(csv, seccionViajes, clave, "viajes", p.viajes());
            fila(csv, seccionViajes, clave, "peso_kg", p.pesoKg());
        }
        fila(csv, "viajes_total", "", "viajes", d.viajes());
        fila(csv, "viajes_total", "", "peso_kg", d.pesoKg());

        for (VolumenRubroDto r : d.volumenPorRubro()) {
            fila(csv, "volumen_por_rubro", r.rubro(), "viajes", r.viajes());
            fila(csv, "volumen_por_rubro", r.rubro(), "peso_kg", r.pesoKg());
        }

        for (InfraccionesTipoDto t : d.infraccionesPorTipo()) {
            String s = "infracciones_por_tipo";
            fila(csv, s, t.tipo(), "detectadas", t.detectadas());
            fila(csv, s, t.tipo(), "confirmadas", t.confirmadas());
            fila(csv, s, t.tipo(), "desestimadas", t.desestimadas());
            fila(csv, s, t.tipo(), "en_proceso", t.enProceso());
            fila(
                csv,
                s,
                t.tipo(),
                "tasa_confirmacion",
                tasa(t.tasaConfirmacion())
            );
        }
        ResumenInfraccionesDto i = d.infracciones();
        String s = "infracciones_total";
        fila(csv, s, "", "detectadas", i.detectadas());
        fila(csv, s, "", "confirmadas", i.confirmadas());
        fila(csv, s, "", "desestimadas", i.desestimadas());
        fila(csv, s, "", "en_proceso", i.enProceso());
        fila(csv, s, "", "tasa_confirmacion", tasa(i.tasaConfirmacion()));
        fila(csv, s, "", "solo_con_guia", String.valueOf(i.soloConGuia()));
        return csv.toString();
    }

    private static String zona(ZonaDto zona) {
        if (zona == null) {
            return "TODAS";
        }
        return String.format(
            Locale.ROOT,
            "%.6f,%.6f radio %s km",
            zona.latitud(),
            zona.longitud(),
            BigDecimal.valueOf(zona.radioKm())
                .stripTrailingZeros()
                .toPlainString()
        );
    }

    /** Con 4 decimales; vacio si no hay detectadas. */
    private static String tasa(Double tasa) {
        return tasa == null ? "" : String.format(Locale.ROOT, "%.4f", tasa);
    }

    private static void fila(
        StringBuilder csv,
        String seccion,
        String clave,
        String indicador,
        Object valor
    ) {
        String texto =
            valor instanceof BigDecimal decimal
                ? decimal.toPlainString()
                : String.valueOf(valor);
        csv.append(campo(seccion))
            .append(SEPARADOR)
            .append(campo(clave))
            .append(SEPARADOR)
            .append(campo(indicador))
            .append(SEPARADOR)
            .append(campo(texto))
            .append(FIN_LINEA);
    }

    /** Entre comillas (duplicadas adentro) si tiene separador, comillas o saltos. */
    static String campo(String valor) {
        if (
            valor.contains(SEPARADOR) ||
            valor.contains("\"") ||
            valor.contains("\n") ||
            valor.contains("\r")
        ) {
            return "\"" + valor.replace("\"", "\"\"") + "\"";
        }
        return valor;
    }
}
