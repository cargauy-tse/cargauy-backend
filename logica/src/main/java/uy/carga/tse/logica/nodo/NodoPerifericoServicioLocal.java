package uy.carga.tse.logica.nodo;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.nodo.ConfiguracionNodosDto;
import uy.carga.tse.datatypes.nodo.CrearNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.DetalleNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.ModificarNodoPerifericoDto;

/**
 * Nodos perifericos registrados por los administradores. Todos (tracking y
 * balanzas) se pueden encender, apagar y consultar por su API de control.
 * Un nodo de tracking apagado deja de publicar eventos; uno de balanzas
 * apagado deja de atender las consultas de pesajes (como si estuviera
 * caido).
 */
@Local
public interface NodoPerifericoServicioLocal {
    /** @param tipo filtro opcional (null = todos) */
    Page<DetalleNodoPerifericoDto> listar(
        String tipo,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    DetalleNodoPerifericoDto obtener(UUID id);

    DetalleNodoPerifericoDto crear(CrearNodoPerifericoDto dto);

    DetalleNodoPerifericoDto modificar(
        UUID id,
        ModificarNodoPerifericoDto dto
    );

    void eliminar(UUID id);

    /**
     * Le pide al nodo que empiece a reportar (tracking) o a atender
     * consultas (balanzas) y guarda el estado que
     * devuelve. Si no responde, queda SIN_RESPUESTA y se lanza
     * ServicioNoDisponibleException.
     */
    DetalleNodoPerifericoDto encender(UUID id);

    /** Como {@link #encender}, pero para que deje de reportar o atender. */
    DetalleNodoPerifericoDto apagar(UUID id);

    /** Consulta el estado del nodo en el momento (lo usa tambien el monitor). */
    DetalleNodoPerifericoDto verificar(UUID id);

    ConfiguracionNodosDto obtenerConfiguracion();

    ConfiguracionNodosDto modificarConfiguracion(ConfiguracionNodosDto dto);
}
