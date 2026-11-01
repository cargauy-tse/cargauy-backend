package uy.carga.tse.entidades.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Los enums se guardan por nombre y la base los restringe con un check (ver
 * las migraciones citadas): agregar, renombrar o quitar un valor requiere una
 * migracion nueva.
 */
class EnumsPersistidosTest {

    @Test
    void losRubrosCoincidenConElCheckDeEmpresasYGuias() {
        // V2__esquema_inicial: empresas.rubro y guias.rubro_cliente
        assertEquals(
            List.of(
                "AGROPECUARIO",
                "ALIMENTOS",
                "COMBUSTIBLES",
                "CONSTRUCCION",
                "FORESTAL",
                "OTRO"
            ),
            nombres(Rubro.values())
        );
    }

    @Test
    void losTiposDeCargaCoincidenConElCheckDeGuias() {
        // V2__esquema_inicial: guias.tipo_carga
        assertEquals(
            List.of("GENERAL", "GRANEL", "REFRIGERADA", "PELIGROSA"),
            nombres(TipoCarga.values())
        );
    }

    @Test
    void losEstadosDeGuiaCoincidenConElCheckDeGuias() {
        // V10__estado_guias: guias.estado
        assertEquals(
            List.of(
                "INCOMPLETA",
                "PENDIENTE",
                "NO_REALIZADA",
                "EN_CURSO",
                "FINALIZADA"
            ),
            nombres(EstadoGuia.values())
        );
    }

    @Test
    void todasLasGuiasIncluyenCadaEstadoEnSuOrden() {
        assertEquals(List.of(EstadoGuia.values()), EstadoGuia.TODAS);
    }

    @Test
    void lasAccionesCoincidenConElCheckDeLaAuditoria() {
        // V23__infracciones_recurrentes: auditorias_infraccion.accion
        assertEquals(
            List.of(
                "DETECCION",
                "PRESENTACION_DESCARGO",
                "CONFIRMACION",
                "DESESTIMACION",
                "DETECCION_RECURRENTE"
            ),
            nombres(AccionInfraccion.values())
        );
    }

    @Test
    void lasEtapasDeUnViajeVanDeLaAperturaAlCierre() {
        assertEquals(
            List.of("APERTURA", "DURANTE", "CIERRE"),
            nombres(EtapaEvento.values())
        );
    }

    private static List<String> nombres(Enum<?>[] valores) {
        return Arrays.stream(valores).map(Enum::name).toList();
    }
}
