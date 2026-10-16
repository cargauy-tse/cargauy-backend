package uy.carga.tse.logica.notificacion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.notificacion.CantidadNotificacionesDto;
import uy.carga.tse.datatypes.notificacion.ResumenNotificacionDto;
import uy.carga.tse.entidades.Infraccion;

@Local
public interface NotificacionServicioLocal {
    /**
     * Avisa a los encargados activos de la empresa de una infraccion recien
     * registrada y devuelve a cuantos aviso. Corre en la transaccion de quien
     * la llama: la deteccion la invoca al registrar la infraccion, asi que el
     * caso y sus avisos se guardan juntos. La constancia en la auditoria la
     * deja quien registra la infraccion.
     */
    int notificarNueva(Infraccion infraccion);

    /** Notificaciones del caller (encargado), de la mas nueva a la mas vieja. */
    Page<ResumenNotificacionDto> listar(
        boolean soloNoLeidas,
        PageRequest pageRequest
    );

    CantidadNotificacionesDto contarNoLeidas();

    /** Solo las del caller; las de otro se responden como inexistentes. */
    void marcarLeida(UUID id);

    void marcarTodasLeidas();
}
