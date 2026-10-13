package uy.carga.tse.logica.usuario;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.Rol;
import uy.carga.tse.logica.autenticacion.Sesion;
import uy.carga.tse.logica.comun.Cedula;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.usuario.UsuarioServicioLocal.NuevoUsuario;

public final class UsuarioMapper {

    private UsuarioMapper() {}

    public static Usuario aEntidad(CrearUsuarioDto dto) {
        return armar(
            dto.ci(),
            dto.nombre(),
            dto.apellido(),
            dto.email(),
            dto.fechaNacimiento()
        );
    }

    public static Usuario aEntidad(ModificarUsuarioDto dto) {
        return armar(
            dto.ci(),
            dto.nombre(),
            dto.apellido(),
            dto.email(),
            dto.fechaNacimiento()
        );
    }

    public static Usuario aEntidad(NuevoUsuario datos) {
        return armar(
            datos.ci(),
            datos.nombre(),
            datos.apellido(),
            datos.email(),
            datos.fechaNacimiento()
        );
    }

    public static Set<Rol> aRoles(CrearUsuarioDto dto) {
        Set<Rol> roles = EnumSet.noneOf(Rol.class);
        if (dto.roles() == null) {
            return roles;
        }
        for (String valor : dto.roles()) {
            String nombre = valor.trim().toUpperCase();
            if (nombre.equals("NINGUNO")) {
                continue;
            }
            try {
                roles.add(Rol.valueOf(nombre));
            } catch (IllegalArgumentException e) {
                throw new ValidacionNegocioException(
                    CodigoError.ROL_INVALIDO,
                    "Rol invalido: " +
                        valor +
                        ". Valores posibles: " +
                        Arrays.toString(Rol.values())
                );
            }
        }
        return roles;
    }

    public static ResumenUsuarioDto aResumen(Usuario u, Set<Rol> roles) {
        return new ResumenUsuarioDto(
            u.getId(),
            u.getCi(),
            u.getNombre(),
            u.getApellido(),
            u.getFechaBaja(),
            roles.stream().sorted().map(Rol::name).toList()
        );
    }

    public static DetalleUsuarioDto aDetalle(Usuario u, Set<Rol> roles) {
        return new DetalleUsuarioDto(
            u.getId(),
            u.getCi(),
            u.getNombre(),
            u.getApellido(),
            u.getEmail(),
            u.getFechaNacimiento(),
            u.getFechaBaja(),
            roles.stream().sorted().map(Rol::name).toList(),
            u.getCreado(),
            u.getActualizado()
        );
    }

    public static DetalleSesionDto aDetalle(Sesion s, Usuario u) {
        return new DetalleSesionDto(
            s.token(),
            "Bearer",
            s.expiraEn(),
            s.rol().name(),
            u.getCi(),
            u.getNombre(),
            u.getApellido()
        );
    }

    private static Usuario armar(
        String ci,
        String nombre,
        String apellido,
        String email,
        java.time.LocalDate fechaNacimiento
    ) {
        String cedula = Cedula.normalizar(ci);
        if (cedula.isEmpty()) {
            throw new ValidacionNegocioException(
                CodigoError.CI_INVALIDA,
                "La cedula no tiene digitos: " + ci
            );
        }
        Usuario usuario = new Usuario();
        usuario.setCi(cedula);
        usuario.setNombre(nombre);
        usuario.setApellido(apellido);
        usuario.setEmail(email.trim());
        usuario.setFechaNacimiento(fechaNacimiento);
        return usuario;
    }
}
