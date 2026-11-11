package uy.carga.tse.logica.usuario;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.datatypes.chofer.DetalleChoferDto;
import uy.carga.tse.datatypes.chofer.ResumenChoferDto;
import uy.carga.tse.datatypes.encargado.DetalleEncargadoDto;
import uy.carga.tse.datatypes.encargado.ResumenEncargadoDto;
import uy.carga.tse.datatypes.usuario.AsignarRolDto;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.EstadoUsuario;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;

@Local
public interface UsuarioServicioLocal {
    /**
     * Datos de un ciudadano nuevo: el que entra por primera vez con gub.uy o
     * el que da de alta un funcionario como encargado de empresa (en ese caso
     * sin correo, que se completa en su primer ingreso).
     */
    record NuevoUsuario(
        String ci,
        String nombre,
        String apellido,
        String email,
        LocalDate fechaNacimiento
    ) {}

    /**
     * Alta de un usuario interno (administrador o autoridad) con todos sus
     * datos: no se consulta la PDI. Cualquier otro rol se rechaza.
     *
     * @throws ConflictoException si la cedula o el correo ya estan registrados
     * @throws ValidacionNegocioException con ROL_INVALIDO si pide un rol que no
     *         es de usuario interno
     */
    DetalleUsuarioDto crearUsuarioInterno(CrearUsuarioDto dto);

    /**
     * Registra a un ciudadano sin contrasenia y sin roles: los roles los
     * asignan los funcionarios (empresas, choferes) y los administradores.
     *
     * @return id del usuario creado
     * @throws ConflictoException con CI_EN_USO o EMAIL_EN_USO si la cedula o
     *         el correo ya estan registrados
     */
    UUID registrarCiudadano(NuevoUsuario datos);

    /**
     * Registra a la persona de la cedula como funcionario, con los datos de la
     * PDI y sin correo ni contrasenia (el correo lo informa gub.uy en su
     * primer ingreso).
     *
     * @throws ConflictoException con CI_EN_USO si la cedula ya tiene usuario
     * @throws ValidacionNegocioException con CI_INVALIDA, PERSONA_NO_ENCONTRADA
     *         o MENOR_DE_EDAD
     * @throws ServicioNoDisponibleException con PDI_NO_DISPONIBLE
     */
    DetalleUsuarioDto agregarFuncionario(String ci);

    /**
     * Caso de uso 3.4.8, pasos 5 a 5.b: asocia a la persona de la cedula como
     * encargado de la empresa. Si ya tiene usuario le crea el rol si no lo
     * tenia, sin tocar sus otros roles (igual que {@link #asignarRol}); si no,
     * la registra con los datos de la PDI y sin correo ni contrasenia.
     * <p>
     * Un encargado solo puede hacerlo en sus propias empresas.
     *
     * @throws RecursoNoEncontradoException con EMPRESA_NO_ENCONTRADA si la
     *         empresa no existe o el caller es un encargado que no la gestiona
     * @throws ConflictoException con EMPRESA_DADA_DE_BAJA, o YA_TIENE_ROL si
     *         ya es encargado de la empresa
     * @throws ValidacionNegocioException con CI_INVALIDA, PERSONA_NO_ENCONTRADA
     *         o MENOR_DE_EDAD
     * @throws ServicioNoDisponibleException con PDI_NO_DISPONIBLE
     */
    DetalleUsuarioDto agregarEncargado(String ci, UUID empresaId);

    /**
     * Igual que {@link #agregarEncargado}, con el rol de chofer.
     */
    DetalleUsuarioDto agregarChofer(String ci, UUID empresaId);

    /**
     * Asigna un rol a un usuario existente. CHOFER y ENCARGADO_EMPRESA se
     * asignan sobre una empresa: si ya lo es de otra, se lo asocia tambien a
     * esta. ADMINISTRADOR y AUTORIDAD entran con contrasenia: si el usuario no
     * tiene, se la asigna la del dto.
     *
     * @throws RecursoNoEncontradoException con USUARIO_NO_ENCONTRADO o
     *         EMPRESA_NO_ENCONTRADA
     * @throws ConflictoException con YA_TIENE_ROL (para CHOFER y
     *         ENCARGADO_EMPRESA, si ya lo es de esa empresa) o
     *         EMPRESA_DADA_DE_BAJA
     * @throws ValidacionNegocioException con ROL_INVALIDO, EMPRESA_REQUERIDA,
     *         EMPRESA_NO_PERMITIDA, CONTRASENIA_REQUERIDA o
     *         CONTRASENIA_NO_PERMITIDA
     */
    DetalleUsuarioDto asignarRol(UUID usuarioId, AsignarRolDto dto);

    /**
     * Guarda el correo del usuario si todavia no tiene uno (el que se creo a
     * partir de la PDI). Si ya tiene, no hace nada.
     *
     * @throws ConflictoException con EMAIL_EN_USO si lo usa otro usuario
     */
    void completarEmail(UUID usuarioId, String email);

    /**
     * @throws ConflictoException si la cedula o el correo los usa otro usuario
     */
    DetalleUsuarioDto modificarUsuario(UUID id, ModificarUsuarioDto dto);

    /**
     * Baja logica: el usuario ya no puede iniciar sesion ni usar sus tokens.
     * Es idempotente: si ya estaba de baja conserva la fecha original.
     *
     * @throws ValidacionNegocioException con AUTO_BAJA_NO_PERMITIDA si un
     *         administrador intenta darse de baja a si mismo
     */
    DetalleUsuarioDto darDeBaja(UUID id);

    /** Revierte la baja logica. Es idempotente. */
    DetalleUsuarioDto darDeAlta(UUID id);

    DetalleUsuarioDto obtener(UUID id) throws RecursoNoEncontradoException;

    /**
     * Perfil del usuario que hace la llamada: sus datos (los de gub.uy y la
     * PDI) y todos sus roles, no solo el de la sesion.
     *
     * @throws RecursoNoEncontradoException con USUARIO_NO_ENCONTRADO si el
     *         token es de un usuario que ya no existe
     */
    DetalleUsuarioDto obtenerPerfil();

    /**
     * Listado paginado. La pagina empieza en 1. Si search no es vacio, se
     * filtra por cedula, nombre y apellido ignorando mayusculas y tildes.
     *
     * @param estado null para no filtrar por estado
     * @param rol    null para no filtrar por rol
     */
    Page<ResumenUsuarioDto> listar(
        String search,
        EstadoUsuario estado,
        Rol rol,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Listado paginado de los choferes activos de la empresa. Los encargados
     * solo pueden ver los de sus empresas. Si search no es vacio, se filtra
     * por cedula, nombre y apellido ignorando mayusculas y tildes.
     */
    Page<ResumenChoferDto> listarChoferesDeEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Detalle de un chofer activo de la empresa. Los encargados solo pueden
     * verlo en sus empresas.
     *
     * @throws RecursoNoEncontradoException con EMPRESA_NO_ENCONTRADA si la
     *         empresa no existe o el caller es un encargado que no la gestiona,
     *         o con CHOFER_NO_ENCONTRADO si no es chofer activo de la empresa
     */
    DetalleChoferDto obtenerChoferDeEmpresa(UUID empresaId, UUID choferId)
        throws RecursoNoEncontradoException;

    /**
     * Listado paginado de los encargados activos de la empresa. Si search no
     * es vacio, se filtra por cedula, nombre y apellido ignorando mayusculas y
     * tildes.
     */
    Page<ResumenEncargadoDto> listarEncargadosDeEmpresa(
        UUID empresaId,
        String search,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    );

    /**
     * Detalle de un encargado activo de la empresa. Los encargados solo
     * pueden verlo en sus empresas.
     *
     * @throws RecursoNoEncontradoException con EMPRESA_NO_ENCONTRADA si la
     *         empresa no existe o el caller es un encargado que no la gestiona,
     *         o con ENCARGADO_NO_ENCONTRADO si no es encargado activo de la empresa
     */
    DetalleEncargadoDto obtenerEncargadoDeEmpresa(
        UUID empresaId,
        UUID encargadoId
    ) throws RecursoNoEncontradoException;
}
