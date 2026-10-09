package uy.carga.tse.logica.mapeo;

import java.util.Arrays;
import uy.carga.tse.datatypes.usuario.CrearUsuarioDto;
import uy.carga.tse.datatypes.usuario.DetalleSesionDto;
import uy.carga.tse.datatypes.usuario.DetalleUsuarioDto;
import uy.carga.tse.datatypes.usuario.ModificarUsuarioDto;
import uy.carga.tse.datatypes.usuario.ResumenUsuarioDto;
import uy.carga.tse.entidades.Usuario;
import uy.carga.tse.entidades.enums.RolInterno;
import uy.carga.tse.logica.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.seguridad.Sesion;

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

    public static RolInterno aRol(CrearUsuarioDto dto) {
        try {
            return RolInterno.valueOf(dto.rol().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidacionNegocioException(
                "Rol invalido: " +
                    dto.rol() +
                    ". Valores posibles: " +
                    Arrays.toString(RolInterno.values())
            );
        }
    }

    public static ResumenUsuarioDto aResumen(Usuario u) {
        return new ResumenUsuarioDto(
            u.getId(),
            u.getCi(),
            u.getNombre(),
            u.getApellido()
        );
    }

    public static DetalleUsuarioDto aDetalle(Usuario u) {
        return new DetalleUsuarioDto(
            u.getId(),
            u.getCi(),
            u.getNombre(),
            u.getApellido(),
            u.getEmail(),
            u.getFechaNacimiento()
        );
    }

    public static DetalleSesionDto aDetalle(Sesion s) {
        return new DetalleSesionDto(
            s.token(),
            "Bearer",
            s.expiraEn(),
            s.rol().name()
        );
    }

    private static Usuario armar(
        String ci,
        String nombre,
        String apellido,
        String email,
        java.time.LocalDate fechaNacimiento
    ) {
        Usuario usuario = new Usuario();
        usuario.setCi(ci.trim());
        usuario.setNombre(nombre);
        usuario.setApellido(apellido);
        usuario.setEmail(email.trim());
        usuario.setFechaNacimiento(fechaNacimiento);
        return usuario;
    }
}
