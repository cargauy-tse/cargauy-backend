package uy.carga.tse.logica.empresa;

import jakarta.annotation.Resource;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.util.UUID;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.usuario.EncargadoEmpresaRepositorio;

/**
 * Chequeos de acceso a los datos de una empresa segun el caller. A quien no
 * tiene acceso se le responde como si el recurso no existiera, para no revelar
 * que existe.
 */
@Stateless
public class AccesoEmpresa {

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    EncargadoEmpresaRepositorio encargadoRepositorio;

    // El caller es el id del usuario y su unico rol el activo (ver
    // IdentityStoreJwt)
    @Resource
    SessionContext contexto;

    /**
     * Si el caller es encargado de la empresa. Cada servicio decide que
     * responder si no lo es (empresa o vehiculo no encontrado, ...).
     */
    public boolean esEncargadoDe(UUID empresaId) {
        return (
            contexto.isCallerInRole(Roles.ENCARGADO_EMPRESA) &&
            encargadoRepositorio.gestiona(
                UUID.fromString(contexto.getCallerPrincipal().getName()),
                empresaId
            )
        );
    }

    /**
     * Una empresa dada de baja se puede consultar (incluidas sus infracciones
     * y descargos) pero no genera actividad nueva: no se modifica, no carga
     * permisos, ni da de alta vehiculos o guias.
     *
     * @throws ConflictoException con EMPRESA_DADA_DE_BAJA
     */
    public static void exigirActiva(Empresa empresa) {
        if (empresa.estaDeBaja()) {
            throw new ConflictoException(
                CodigoError.EMPRESA_DADA_DE_BAJA,
                "La empresa esta dada de baja: " + empresa.getId()
            );
        }
    }

    /**
     * Si el caller ve los datos de cualquier empresa: los funcionarios (que
     * las fiscalizan) y las autoridades (que solo las consultan).
     */
    public boolean veTodas() {
        return (
            contexto.isCallerInRole(Roles.FUNCIONARIO) ||
            contexto.isCallerInRole(Roles.AUTORIDAD)
        );
    }

    /**
     * Para leer los datos de la empresa: los funcionarios y las autoridades
     * ven cualquiera, los encargados solo las suyas. Si no existe o no tiene
     * acceso, la empresa no se encuentra.
     */
    public void exigirAcceso(UUID empresaId) {
        boolean puedeVer = veTodas()
            ? empresaRepositorio.findById(empresaId).isPresent()
            : esEncargadoDe(empresaId);
        if (!puedeVer) {
            throw new RecursoNoEncontradoException(
                CodigoError.EMPRESA_NO_ENCONTRADA,
                "Empresa no encontrada: " + empresaId
            );
        }
    }
}
