package uy.carga.tse.logica.usuario;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Local;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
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
     * @throws ConflictoException si la cedula o el correo ya estan registrados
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
     * Caso de uso 3.4.8, pasos 5, 5.a y 5.b: el rol de encargado de empresa
     * del ciudadano con esa cedula. Si el usuario existe y no tiene el rol se
     * lo agrega sin tocar sus otros roles; si no existe lo registra con los
     * datos de la PDI, sin correo ni contrasenia, y con ese unico rol.
     *
     * @param ci cedula ya normalizada (solo digitos)
     * @return id del {@code EncargadoEmpresa}
     * @throws ConflictoException con USUARIO_DADO_DE_BAJA si el usuario existe
     *         pero esta dado de baja
     * @throws ValidacionNegocioException con PERSONA_NO_ENCONTRADA si la PDI no
     *         conoce la cedula, o MENOR_DE_EDAD
     * @throws ServicioNoDisponibleException con PDI_NO_DISPONIBLE
     */
    UUID asegurarEncargado(String ci);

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
}
