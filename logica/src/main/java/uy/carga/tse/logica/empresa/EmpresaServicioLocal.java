package uy.carga.tse.logica.empresa;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.empresa.CrearEmpresaDto;
import uy.carga.tse.datatypes.empresa.DetalleEmpresaDto;
import uy.carga.tse.datatypes.empresa.ModificarEmpresaDto;
import uy.carga.tse.datatypes.empresa.ResumenEmpresaDto;
import uy.carga.tse.datatypes.permiso.DetallePermisoDto;
import uy.carga.tse.datatypes.permiso.ReemplazarPermisoDto;
import uy.carga.tse.datatypes.permiso.ValidacionPermisoDto;
import uy.carga.tse.logica.archivos.ArchivoServicioLocal.ArchivoSubido;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Local
public interface EmpresaServicioLocal {
    /**
     * Caso de uso 3.4.8: registra la empresa y le asocia como encargado al
     * ciudadano de la cedula indicada (ver
     * {@code UsuarioServicioLocal.agregarEncargado}).
     *
     * @throws ValidacionNegocioException con CI_INVALIDA, RUBRO_INVALIDO,
     *         PERSONA_NO_ENCONTRADA o MENOR_DE_EDAD
     * @throws ConflictoException con NUMERO_EMPRESA_EN_USO
     * @throws ServicioNoDisponibleException con PDI_NO_DISPONIBLE
     */
    DetalleEmpresaDto crearEmpresa(CrearEmpresaDto dto);

    DetalleEmpresaDto modificarEmpresa(UUID id, ModificarEmpresaDto dto);

    /** Baja logica de la empresa. Es idempotente. */
    void eliminarEmpresa(UUID id);

    DetalleEmpresaDto obtener(UUID id) throws RecursoNoEncontradoException;

    /**
     * Listado paginado. La pagina empieza en 1.
     *
     * @param search texto a buscar en nombre, numero y razon social; vacio no
     *        filtra
     * @param rubros rubros a incluir; vacio incluye todos
     * @throws ValidacionNegocioException con RUBRO_INVALIDO
     */
    Page<ResumenEmpresaDto> listar(
        String search,
        List<String> rubros,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Todas las empresas por nombre, sin paginar.
     *
     * @param soloActivas true para excluir las dadas de baja
     */
    List<ResumenEmpresaDto> listarTodas(boolean soloActivas);

    /**
     * Empresas del que llama, por nombre: las que gestiona si es encargado,
     * las que trabaja si es chofer.
     */
    List<ResumenEmpresaDto> listarMias();

    /**
     * Crea o reemplaza el permiso de la empresa. Solo para sus encargados. El
     * archivo tiene que ser un PDF.
     */
    DetallePermisoDto reemplazarPermiso(
        UUID empresaId,
        ReemplazarPermisoDto dto,
        ArchivoSubido archivo
    );

    /**
     * Caso de uso "Validar permiso de empresa": consulta publica (sin sesion)
     * con los datos impresos en el permiso. Solo informa el estado de
     * habilitacion (R17). Si el numero no existe o el codigo no coincide
     * responde NO_ENCONTRADO, sin distinguir un caso del otro.
     */
    ValidacionPermisoDto validarPermiso(String numero, String codigo);
}
