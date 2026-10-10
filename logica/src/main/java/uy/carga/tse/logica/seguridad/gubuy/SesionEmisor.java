package uy.carga.tse.logica.seguridad.gubuy;

import uy.carga.tse.entidades.enums.Rol;

/**
 * Convierte una identidad verificada por gub.uy en el JWT de sesion de la plataforma.
 * Implementacion: {@link SesionEmisorJwt}.
 */
public interface SesionEmisor {

    /**
     * @param identidad     identidad ya verificada por ID Uruguay
     * @param rolSolicitado rol con el que el usuario quiere entrar; null si el cliente no lo indico
     *                      (solo es valido si el usuario tiene un unico rol habilitado para gub.uy)
     * @return el JWT firmado por {@code ServicioJwt}
     * @throws GubUyAuthException si el usuario no puede entrar: menor de edad, sin rol, rol no habilitado
     *                            para gub.uy o rol ambiguo
     */
    String emitirToken(GubUyIdentity identidad, Rol rolSolicitado);
}
