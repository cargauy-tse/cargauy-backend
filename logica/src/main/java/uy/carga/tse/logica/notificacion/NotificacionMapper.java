package uy.carga.tse.logica.notificacion;

import org.mapstruct.Mapper;
import uy.carga.tse.datatypes.notificacion.ResumenNotificacionDto;
import uy.carga.tse.logica.comun.ConfiguracionMappers;

@Mapper(config = ConfiguracionMappers.class)
public interface NotificacionMapper {
    ResumenNotificacionDto aResumen(FilaNotificacion fila);
}
