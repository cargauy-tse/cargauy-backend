package uy.carga.tse.logica.infraccion;

import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.UUID;
import uy.carga.tse.datatypes.infraccion.CrearDescargoDto;
import uy.carga.tse.datatypes.infraccion.DetalleInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResolverInfraccionDto;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionDto;

@Local
public interface InfraccionServicioLocal {
    /**
     * Registra una infraccion detectada automaticamente y la notifica a los
     * encargados de la empresa, en la misma transaccion: el caso nace NOTIFICADA
     * y con el plazo de descargo corriendo. Si falta la configuracion del
     * sistema no se registra nada. Para la deteccion: no chequea el caller.
     * <p>
     * Es idempotente por {@link NuevaInfraccion#claveHecho()}: si el hecho ya
     * genero un caso no se crea otro ni se vuelve a notificar.
     *
     * @return id del caso (el nuevo o el que ya existia) y si se registro
     *     ahora o ya existia
     */
    ResultadoInfraccion registrar(NuevaInfraccion nueva);

    /**
     * Bandeja de trabajo de los funcionarios, de la mas reciente a la mas
     * vieja. Los filtros en null no filtran.
     */
    Page<ResumenInfraccionDto> bandeja(
        String estado,
        String tipo,
        UUID empresaId,
        PageRequest pageRequest
    );

    /**
     * Infracciones de la empresa. Los encargados solo pueden ver las de sus
     * empresas; los funcionarios, las de cualquiera.
     */
    Page<ResumenInfraccionDto> listarDeEmpresa(
        UUID empresaId,
        PageRequest pageRequest
    );

    /**
     * Detalle con la evidencia, el descargo y la resolucion. Funcionarios ven
     * cualquiera, con la pista de auditoria; los administradores cualquiera,
     * sin la auditoria (la consultan aparte) y sin poder actuar; los
     * encargados solo las de sus empresas y sin la auditoria.
     */
    DetalleInfraccionDto obtener(UUID id);

    /**
     * Acta de la infraccion en PDF: los datos del caso, la evidencia, el
     * descargo y la resolucion (o que todavia no los hay). La ven los mismos
     * que el detalle; la pista de auditoria no se incluye.
     */
    ActaInfraccion acta(UUID id);

    /**
     * Descargo de la empresa: solo los encargados de la empresa, con la
     * infraccion NOTIFICADA y dentro del plazo. Pasa a EN_DESCARGO.
     */
    DetalleInfraccionDto presentarDescargo(UUID id, CrearDescargoDto dto);

    /**
     * Resolucion de un funcionario: confirma o desestima, con fundamento. Se
     * puede resolver con el descargo presentado o, si no se presento, una vez
     * vencido el plazo.
     */
    DetalleInfraccionDto resolver(UUID id, ResolverInfraccionDto dto);
}
