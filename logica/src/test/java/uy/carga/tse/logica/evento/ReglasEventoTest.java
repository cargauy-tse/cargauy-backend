package uy.carga.tse.logica.evento;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.EventoCarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.EventoViaje;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;

class ReglasEventoTest {

    private static final Instant FIN = Instant.parse("2026-10-16T18:00:00Z");

    @Test
    void elInicioRequiereLaGuiaPendienteONoRealizada() {
        acepta(EstadoGuia.PENDIENTE, null, new EventoInicio());
        acepta(EstadoGuia.NO_REALIZADA, null, new EventoInicio());
        rechaza(
            EstadoGuia.INCOMPLETA,
            null,
            new EventoInicio(),
            CodigoError.GUIA_INCOMPLETA
        );
        rechaza(
            EstadoGuia.EN_CURSO,
            null,
            new EventoInicio(),
            CodigoError.VIAJE_YA_INICIADO
        );
        rechaza(
            EstadoGuia.FINALIZADA,
            fin(true),
            new EventoInicio(),
            CodigoError.VIAJE_YA_INICIADO
        );
    }

    @Test
    void losEventosIntermediosRequierenElViajeEnCurso() {
        acepta(EstadoGuia.EN_CURSO, null, carga(FIN));
        rechaza(
            EstadoGuia.PENDIENTE,
            null,
            carga(FIN),
            CodigoError.VIAJE_NO_INICIADO
        );
        rechaza(
            EstadoGuia.FINALIZADA,
            fin(false),
            carga(FIN.minusSeconds(60)),
            CodigoError.VIAJE_FINALIZADO
        );
    }

    @Test
    void aceptaEventosAnterioresAUnFinAutogenerado() {
        acepta(EstadoGuia.FINALIZADA, fin(true), carga(FIN));
        rechaza(
            EstadoGuia.FINALIZADA,
            fin(true),
            carga(FIN.plusSeconds(1)),
            CodigoError.VIAJE_FINALIZADO
        );
    }

    @Test
    void elFinRequiereElViajeEnCursoOUnFinAutogenerado() {
        acepta(EstadoGuia.EN_CURSO, null, new EventoFin());
        acepta(EstadoGuia.FINALIZADA, fin(true), new EventoFin());
        rechaza(
            EstadoGuia.PENDIENTE,
            null,
            new EventoFin(),
            CodigoError.VIAJE_NO_INICIADO
        );
        rechaza(
            EstadoGuia.FINALIZADA,
            fin(false),
            new EventoFin(),
            CodigoError.VIAJE_FINALIZADO
        );
    }

    @Test
    void elEstadoCambiaSoloConElInicioYElFin() {
        Guia guia = guia(EstadoGuia.EN_CURSO);

        assertEquals(
            EstadoGuia.EN_CURSO,
            ReglasEvento.estadoTras(
                guia(EstadoGuia.PENDIENTE),
                new EventoInicio()
            )
        );
        assertEquals(
            EstadoGuia.EN_CURSO,
            ReglasEvento.estadoTras(guia, carga(FIN))
        );
        assertEquals(
            EstadoGuia.FINALIZADA,
            ReglasEvento.estadoTras(guia, new EventoFin())
        );
    }

    private static void acepta(
        EstadoGuia estado,
        EventoFin finActual,
        EventoViaje nuevo
    ) {
        assertDoesNotThrow(() ->
            ReglasEvento.validar(guia(estado), finActual, nuevo)
        );
    }

    private static void rechaza(
        EstadoGuia estado,
        EventoFin finActual,
        EventoViaje nuevo,
        CodigoError codigo
    ) {
        ConflictoException e = assertThrows(ConflictoException.class, () ->
            ReglasEvento.validar(guia(estado), finActual, nuevo)
        );
        assertEquals(codigo, e.codigo());
    }

    private static Guia guia(EstadoGuia estado) {
        Guia guia = new Guia();
        guia.setEstado(estado);
        return guia;
    }

    private static EventoFin fin(boolean autogenerado) {
        EventoFin fin = new EventoFin();
        fin.setTimestamp(FIN);
        fin.setAutogenerado(autogenerado);
        return fin;
    }

    private static EventoCarga carga(Instant timestamp) {
        EventoCarga carga = new EventoCarga();
        carga.setTimestamp(timestamp);
        return carga;
    }
}
