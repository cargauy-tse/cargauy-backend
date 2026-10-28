package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;

@Local
public interface InfraccionRecurrenteServicioLocal {
    /**
     * Si la empresa de la
     * infraccion confirmada acumula, dentro del periodo configurado, la
     * cantidad minima de infracciones confirmadas del mismo tipo que no se
     * contaron para otra recurrente, crea la recurrente, le asocia esa
     * cantidad (las mas viejas) y la registra en la pista de auditoria. Asi
     * la siguiente recurrente del tipo necesita otras tantas infracciones.
     *
     * Asincronico: vuelve enseguida y la verificacion corre en otro hilo, en
     * su propia transaccion. Si la infraccion no existe o no esta CONFIRMADA
     * no hace nada. Es idempotente: recalcula siempre desde el estado actual.
     * Para la deteccion: no chequea el caller.
     */
    void verificar(UUID infraccionId);

    /**
     * Listado de los funcionarios, de la mas reciente a la mas vieja. Los
     * filtros en null no filtran.
     */
    Page<ResumenInfraccionRecurrenteDto> listar(
        String tipo,
        UUID empresaId,
        PageRequest pageRequest
    );
}
