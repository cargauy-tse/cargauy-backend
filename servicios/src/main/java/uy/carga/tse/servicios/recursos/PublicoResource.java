package uy.carga.tse.servicios.recursos;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import uy.carga.tse.datatypes.permiso.ValidarPermisoParams;
import uy.carga.tse.logica.empresa.EmpresaServicioLocal;
import uy.carga.tse.logica.estadistica.EstadisticaPublicaServicioLocal;

/**
 * Funcionalidades publicas del frontoffice: no requieren sesion (sin
 * {@code @RolesAllowed}). Lo que se publica esta agregado o es una consulta
 * puntual que solo informa el estado de habilitacion (R17).
 */
@Path("/publico")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class PublicoResource {

    // Las estadisticas cambian poco: se pueden cachear unos minutos
    private static final String CACHE_ESTADISTICAS = "public, max-age=300";

    @Inject
    EmpresaServicioLocal empresaServicio;

    @Inject
    EstadisticaPublicaServicioLocal estadisticaServicio;

    /** Listados de informacion publica (agregados, ver AC05). */
    @GET
    @Path("/estadisticas")
    public Response estadisticas() {
        return Response.ok(estadisticaServicio.obtener())
            .header("Cache-Control", CACHE_ESTADISTICAS)
            .build();
    }

    /**
     * Validacion del permiso de una empresa con el numero de empresa y el
     * codigo de validacion impresos en el permiso. Siempre responde 200: que
     * no se encuentre es un resultado (NO_ENCONTRADO), no un error.
     */
    @GET
    @Path("/permisos/validacion")
    public Response validarPermiso(@BeanParam @Valid ValidarPermisoParams p) {
        return Response.ok(
            empresaServicio.validarPermiso(p.getNumero(), p.getCodigo())
        )
            .header("Cache-Control", "no-store")
            .build();
    }
}
