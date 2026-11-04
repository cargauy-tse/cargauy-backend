package uy.carga.tse.logica.viaje;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EventoDescarga;
import uy.carga.tse.entidades.EventoFin;
import uy.carga.tse.entidades.EventoInicio;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.Vehiculo;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.infraccion.InfraccionServicioLocal;
import uy.carga.tse.logica.pesaje.ConsultaPesajes;
import uy.carga.tse.logica.pesaje.Pesaje;
import uy.carga.tse.logica.pesaje.SistemaBalanzas;

class AuditoriaEventosViajeTest {

    private final AuditoriaEventosViaje auditoria = new AuditoriaEventosViaje();
    private final Guia guia = conId(new Guia());
    private final Vehiculo vehiculo = conId(new Vehiculo());
    private final EventoInicio inicio = conId(new EventoInicio());
    private final EventoFin fin = conId(new EventoFin());
    private final EventoDescarga descarga = conId(new EventoDescarga());
    private ViajeFinalizado mensaje;

    @BeforeEach
    void preparar() {
        auditoria.viajes = mock(ViajesAuditables.class);
        auditoria.configuracionRepositorio = mock(
            ConfiguracionRepositorio.class
        );
        auditoria.balanzas = mock(SistemaBalanzas.class);
        auditoria.infraccionServicio = mock(InfraccionServicioLocal.class);

        guia.setEmpresa(conId(new Empresa()));
        vehiculo.setMatricula("SAB1234");
        vehiculo.setCapacidad(new BigDecimal("10000"));
        // 23:00 en Uruguay del 19 al 18:00 del 20
        inicio.setTimestamp(Instant.parse("2026-10-20T02:00:00Z"));
        fin.setTimestamp(Instant.parse("2026-10-20T21:00:00Z"));
        // Descarga sin carga previa: secuencia imposible
        descarga.setTimestamp(Instant.parse("2026-10-20T12:00:00Z"));
        descarga.setPeso(new BigDecimal("500"));
        mensaje = new ViajeFinalizado(guia.getId(), fin.getId());
        when(auditoria.viajes.cargar(mensaje)).thenReturn(
            Optional.of(
                new ViajeAuditable(
                    guia,
                    vehiculo,
                    inicio,
                    fin,
                    List.of(inicio, descarga, fin)
                )
            )
        );

        ConfiguracionSistema configuracion = new ConfiguracionSistema();
        configuracion.setToleranciaExcesoCarga(new BigDecimal("100"));
        configuracion.setToleranciaDiferenciaPesoBalanzas(
            new BigDecimal("100")
        );
        when(auditoria.configuracionRepositorio.actual()).thenReturn(
            Optional.of(configuracion)
        );
    }

    @Test
    void pideLosPesajesDeLosDiasDelViajeEnHoraDeUruguay() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        when(
            auditoria.balanzas.pesajesDe(
                "SAB1234",
                LocalDate.of(2026, 10, 19),
                LocalDate.of(2026, 10, 20)
            )
        ).thenReturn(new ConsultaPesajes(dosPesajes(), List.of()));

        auditoria.auditar(mensaje);

        verify(auditoria.infraccionServicio).registrar(
            argThat(
                i -> i.tipo() == TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE
            )
        );
        verify(auditoria.infraccionServicio).registrar(
            argThat(i -> i.tipo() == TipoInfraccion.EVENTO_NO_NOTIFICADO)
        );
    }

    private static List<Pesaje> dosPesajes() {
        return List.of(
            new Pesaje(
                "SAB1234",
                Instant.parse("2026-10-20T10:00:00Z"),
                new BigDecimal("15000"),
                "balanzas-este"
            ),
            new Pesaje(
                "SAB1234",
                Instant.parse("2026-10-20T14:00:00Z"),
                new BigDecimal("20000"),
                "balanzas-oeste"
            )
        );
    }

    @Test
    void conUnNodoCaidoAuditaConLosPesajesDeLosDemas() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        when(auditoria.balanzas.pesajesDe(any(), any(), any())).thenReturn(
            new ConsultaPesajes(dosPesajes(), List.of("balanzas-norte"))
        );

        auditoria.auditar(mensaje);

        verify(auditoria.infraccionServicio).registrar(
            argThat(i -> i.tipo() == TipoInfraccion.EVENTO_NO_NOTIFICADO)
        );
    }

    @Test
    void siNoRespondeNingunNodoRegistraLoDemasYFalla() {
        when(auditoria.balanzas.configurado()).thenReturn(true);
        when(auditoria.balanzas.pesajesDe(any(), any(), any())).thenThrow(
            new ServicioNoDisponibleException(
                CodigoError.BALANZAS_NO_DISPONIBLE,
                "sin respuesta"
            )
        );

        assertThrows(ServicioNoDisponibleException.class, () ->
            auditoria.auditar(mensaje)
        );

        verify(auditoria.infraccionServicio).registrar(
            argThat(
                i -> i.tipo() == TipoInfraccion.SECUENCIA_DE_EVENTOS_IMPOSIBLE
            )
        );
    }

    @Test
    void sinSistemaDeBalanzasNoAuditaEventoNoNotificado() {
        when(auditoria.balanzas.configurado()).thenReturn(false);

        auditoria.auditar(mensaje);

        verify(auditoria.balanzas, never()).pesajesDe(any(), any(), any());
        verify(auditoria.infraccionServicio, never()).registrar(
            argThat(i -> i.tipo() == TipoInfraccion.EVENTO_NO_NOTIFICADO)
        );
    }

    @Test
    void noAuditaUnMensajeObsoleto() {
        ViajeFinalizado obsoleto = new ViajeFinalizado(
            guia.getId(),
            conId(new EventoFin()).getId()
        );
        when(auditoria.viajes.cargar(obsoleto)).thenReturn(Optional.empty());

        auditoria.auditar(obsoleto);

        verify(auditoria.infraccionServicio, never()).registrar(any());
    }
}
