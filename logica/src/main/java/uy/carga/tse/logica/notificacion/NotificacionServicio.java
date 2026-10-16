package uy.carga.tse.logica.notificacion;

import jakarta.annotation.Resource;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.notificacion.CantidadNotificacionesDto;
import uy.carga.tse.datatypes.notificacion.ResumenNotificacionDto;
import uy.carga.tse.entidades.EncargadoEmpresa;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.Notificacion;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;

@Stateless
public class NotificacionServicio implements NotificacionServicioLocal {

    private static final Logger log = LoggerFactory.getLogger(
        NotificacionServicio.class
    );

    @Inject
    NotificacionRepositorio notificacionRepositorio;

    @Inject
    EncargadoEmpresaRepositorio encargadoRepositorio;

    @Inject
    NotificacionMapper notificacionMapper;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Override
    public int notificarNueva(Infraccion infraccion) {
        Instant ahora = reloj.instant();
        List<EncargadoEmpresa> encargados =
            encargadoRepositorio.activosDeEmpresa(
                infraccion.getEmpresa().getId()
            );
        for (EncargadoEmpresa encargado : encargados) {
            Notificacion notificacion = new Notificacion();
            notificacion.setTimestamp(ahora);
            notificacion.setLeida(false);
            notificacion.setEncargado(encargado);
            notificacion.setInfraccion(infraccion);
            notificacionRepositorio.insert(notificacion);
        }

        if (encargados.isEmpty()) {
            log.warn(
                "Infraccion {} notificada sin destinatarios: la empresa {}" +
                    " no tiene encargados activos",
                infraccion.getId(),
                infraccion.getEmpresa().getId()
            );
        }
        return encargados.size();
    }

    @Override
    public Page<ResumenNotificacionDto> listar(
        boolean soloNoLeidas,
        PageRequest pageRequest
    ) {
        return Persistencia.mapear(
            notificacionRepositorio.deUsuario(
                caller(),
                soloNoLeidas,
                pageRequest
            ),
            notificacionMapper::aResumen
        );
    }

    @Override
    public CantidadNotificacionesDto contarNoLeidas() {
        return new CantidadNotificacionesDto(
            notificacionRepositorio.noLeidas(caller())
        );
    }

    @Override
    public void marcarLeida(UUID id) {
        Notificacion notificacion = notificacionRepositorio
            .delUsuario(id, caller())
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.NOTIFICACION_NO_ENCONTRADA,
                    "Notificacion no encontrada: " + id
                )
            );
        if (!notificacion.isLeida()) {
            notificacion.setLeida(true);
            notificacionRepositorio.update(notificacion);
        }
    }

    @Override
    public void marcarTodasLeidas() {
        notificacionRepositorio.marcarTodasLeidas(caller());
    }

    private UUID caller() {
        return UUID.fromString(contexto.getCallerPrincipal().getName());
    }
}
