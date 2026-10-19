package uy.carga.tse.logica.evento;

import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.evento.CrearEventoViajeDto;
import uy.carga.tse.datatypes.evento.DetalleEventoViajeDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;

@Local
public interface EventoViajeServicioLocal {
    /**
     * Registra un evento del viaje de la guia. Solo para el chofer asignado a
     * la guia; para cualquier otro la guia no existe.
     * <p>
     * Es idempotente: si el id del evento ya esta registrado en esa guia
     * devuelve el existente (con {@code nuevo = false}) sin volver a
     * validarlo, para que la app pueda reenviar lo que sincronizo sin
     * conexion. Las reglas segun la etapa del viaje estan en
     * {@link ReglasEvento}.
     */
    EventoRegistrado registrar(UUID guiaId, CrearEventoViajeDto dto);

    /**
     * Igual que {@link #registrar(UUID, CrearEventoViajeDto)}, adjuntando las
     * fotos del evento. Solo los incidentes aceptan archivos, hasta
     * {@code EventoViajeServicio.MAXIMO_ARCHIVOS}, y tienen que ser imagenes
     * (el tipo se detecta por el contenido). Si el evento ya estaba registrado
     * los archivos se ignoran: son los del primer envio.
     */
    EventoRegistrado registrar(
        UUID guiaId,
        CrearEventoViajeDto dto,
        List<ArchivoSubido> archivos
    );

    /**
     * Eventos del viaje de la guia en orden cronologico (segun el dispositivo),
     * con las fotos de los incidentes. Para el chofer asignado y los
     * encargados de la empresa de la guia; para cualquier otro la guia no
     * existe.
     */
    List<DetalleEventoViajeDto> listar(UUID guiaId);

    /**
     * Fin automatico del viaje (lo invoca {@link FinalizacionViajes}, no el
     * chofer). Si la guia ya no esta en curso no hace nada.
     */
    void finalizarPorVencimiento(UUID guiaId);
}
