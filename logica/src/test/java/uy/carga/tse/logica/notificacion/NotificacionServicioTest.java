package uy.carga.tse.logica.notificacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uy.carga.tse.logica.testsupport.Entidades.conId;

import jakarta.ejb.SessionContext;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.EncargadoEmpresa;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.Notificacion;
import uy.carga.tse.entidades.enums.TipoInfraccion;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.testsupport.MutableClock;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;

class NotificacionServicioTest {

    private static final Instant AHORA = Instant.parse("2026-10-12T15:00:00Z");
    private static final UUID USUARIO_ID = UUID.randomUUID();

    private final NotificacionServicio servicio = new NotificacionServicio();
    private final Empresa empresa = conId(new Empresa());
    private final EncargadoEmpresa ana = conId(new EncargadoEmpresa());
    private final EncargadoEmpresa beto = conId(new EncargadoEmpresa());
    private Infraccion infraccion;

    @BeforeEach
    void preparar() {
        servicio.notificacionRepositorio = mock(NotificacionRepositorio.class);
        servicio.encargadoRepositorio = mock(EncargadoEmpresaRepositorio.class);
        servicio.contexto = mock(SessionContext.class);
        servicio.notificacionMapper = new NotificacionMapperImpl();
        servicio.reloj = new MutableClock(AHORA);

        infraccion = conId(new Infraccion());
        infraccion.setTipo(TipoInfraccion.DESVIO_DE_RUTA);
        infraccion.setEmpresa(empresa);

        Principal caller = USUARIO_ID::toString;
        when(servicio.contexto.getCallerPrincipal()).thenReturn(caller);
        when(
            servicio.encargadoRepositorio.activosDeEmpresa(empresa.getId())
        ).thenReturn(List.of(ana, beto));
    }

    @Test
    void avisaACadaEncargadoYDevuelveLaCantidad() {
        assertEquals(2, servicio.notificarNueva(infraccion));

        verify(servicio.notificacionRepositorio, times(2)).insert(
            argThat(
                (Notificacion n) ->
                    n.getInfraccion() == infraccion &&
                    !n.isLeida() &&
                    AHORA.equals(n.getTimestamp())
            )
        );
        verify(servicio.notificacionRepositorio).insert(
            argThat((Notificacion n) -> n.getEncargado() == ana)
        );
        verify(servicio.notificacionRepositorio).insert(
            argThat((Notificacion n) -> n.getEncargado() == beto)
        );
    }

    @Test
    void avanzaAunqueLaEmpresaNoTengaEncargados() {
        when(
            servicio.encargadoRepositorio.activosDeEmpresa(empresa.getId())
        ).thenReturn(List.of());

        assertEquals(0, servicio.notificarNueva(infraccion));

        verify(servicio.notificacionRepositorio, never()).insert(any());
    }

    @Test
    void marcaLeidaUnaNotificacionPropia() {
        Notificacion notificacion = conId(new Notificacion());
        when(
            servicio.notificacionRepositorio.delUsuario(
                notificacion.getId(),
                USUARIO_ID
            )
        ).thenReturn(Optional.of(notificacion));

        servicio.marcarLeida(notificacion.getId());

        verify(servicio.notificacionRepositorio).update(
            argThat(Notificacion::isLeida)
        );
    }

    @Test
    void laNotificacionDeOtroSeRespondeComoInexistente() {
        UUID ajena = UUID.randomUUID();
        when(
            servicio.notificacionRepositorio.delUsuario(ajena, USUARIO_ID)
        ).thenReturn(Optional.empty());

        RecursoNoEncontradoException e = assertThrows(
            RecursoNoEncontradoException.class,
            () -> servicio.marcarLeida(ajena)
        );

        assertEquals(CodigoError.NOTIFICACION_NO_ENCONTRADA, e.codigo());
    }

    @Test
    void cuentaLasNoLeidasDelCaller() {
        when(servicio.notificacionRepositorio.noLeidas(USUARIO_ID)).thenReturn(
            3L
        );

        assertEquals(3L, servicio.contarNoLeidas().noLeidas());
    }
}
