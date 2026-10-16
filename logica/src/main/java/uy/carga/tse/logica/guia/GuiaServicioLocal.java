package uy.carga.tse.logica.guia;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.guia.CrearGuiaDto;
import uy.carga.tse.datatypes.guia.DetalleGuiaDto;
import uy.carga.tse.datatypes.guia.ModificarGuiaDto;
import uy.carga.tse.datatypes.guia.ResumenGuiaDto;

@Local
public interface GuiaServicioLocal {
    /**
     * Crea una guia de la empresa. Solo para los encargados de la empresa. El
     * vehiculo y el chofer son opcionales; si se pasan tienen que ser de la
     * empresa.
     */
    DetalleGuiaDto crearGuia(CrearGuiaDto dto);

    /**
     * Reemplaza los datos de la guia, con las mismas validaciones que el alta.
     * Solo para los encargados de la empresa de la guia, y solo antes del
     * viaje: si la fecha ya paso o el viaje ya empezo no se puede modificar.
     */
    DetalleGuiaDto modificarGuia(UUID id, ModificarGuiaDto dto);

    /**
     * Para los funcionarios, cualquier guia; para los encargados, las de sus
     * empresas; para los choferes, las que tienen asignadas.
     */
    DetalleGuiaDto obtener(UUID id);

    /**
     * Guias de la empresa. Los funcionarios ven las de cualquier empresa, los
     * encargados las de sus empresas y los choferes solo las que tienen
     * asignadas, de una empresa para la que trabajan.
     */
    Page<ResumenGuiaDto> listarPorEmpresa(
        UUID empresaId,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );
}
