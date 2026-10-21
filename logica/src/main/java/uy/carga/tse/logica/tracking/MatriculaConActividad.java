package uy.carga.tse.logica.tracking;

import java.time.LocalDate;
import java.util.Set;

/**
 * Matricula distinta con actividad de tracking en la ventana auditada, con
 * las fechas (dia calendario, zona America/Montevideo) en que tuvo eventos
 * y cuantos eventos tuvo en total.
 */
record MatriculaConActividad(
    String matricula,
    Set<LocalDate> fechas,
    long cantidadEventos
) {}
