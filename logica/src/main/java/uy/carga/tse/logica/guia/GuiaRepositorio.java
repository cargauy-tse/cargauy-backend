package uy.carga.tse.logica.guia;

import jakarta.data.Order;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.data.repository.CrudRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import uy.carga.tse.entidades.Guia;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.Rubro;
import uy.carga.tse.entidades.enums.TipoCarga;

/**
 * El detalle y el resumen leen el usuario del chofer (choferId es el id del
 * usuario): las consultas traen el chofer con join fetch. findById no lo trae
 * (es LAZY), por eso se usa conChofer. La matricula y el nombre del chofer
 * salen de {@link #asignaciones}.
 */
@Transactional
@Repository
public interface GuiaRepositorio extends CrudRepository<Guia, UUID> {
    @Query("from Guia g left join fetch g.chofer where g.id = :id")
    Optional<Guia> conChofer(UUID id);

    @Query("from Guia g left join fetch g.vehiculo where g.id = :id")
    Optional<Guia> conVehiculo(UUID id);

    /**
     * Guias de la empresa en alguno de esos estados cuya matricula contiene el
     * patron (ver Busqueda#patron; "%" no filtra), con esos rubros y tipos
     * de carga.
     */
    @Query(
        "select g from Guia g left join fetch g.chofer left join g.vehiculo v" +
            " where g.empresa.id = :empresaId" +
            " and g.estado in :estados" +
            " and g.rubroCliente in :rubros" +
            " and g.tipoCarga in :tiposCarga" +
            " and coalesce(lower(v.matricula), '') like :patron escape '\\'"
    )
    Page<Guia> porEmpresa(
        UUID empresaId,
        Collection<EstadoGuia> estados,
        Collection<Rubro> rubros,
        Collection<TipoCarga> tiposCarga,
        String patron,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /**
     * Guias de todas las empresas en alguno de esos estados, con esos rubros
     * y tipos de carga, sin filtrar por texto. Sin joins en el where: el
     * conteo del Page recorre solo guias (los left join a uno sin usar los
     * descarta Postgres; la empresa es obligatoria, asi que da lo mismo que
     * un inner join).
     */
    @Query(
        "select g from Guia g left join fetch g.empresa left join fetch g.chofer" +
            " where g.estado in :estados" +
            " and g.rubroCliente in :rubros" +
            " and g.tipoCarga in :tiposCarga"
    )
    Page<Guia> todas(
        Collection<EstadoGuia> estados,
        Collection<Rubro> rubros,
        Collection<TipoCarga> tiposCarga,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /**
     * Como {@link #todas}, pero solo las guias cuya matricula o nombre de
     * empresa (sin tildes) contiene el patron (ver Busqueda#patron; no
     * llamar con Busqueda#SIN_FILTRO). Las subconsultas filtran las tablas
     * chicas y las guias se buscan por indice de la clave foranea.
     */
    @Query(
        "select g from Guia g left join fetch g.empresa left join fetch g.chofer" +
            " where g.estado in :estados" +
            " and g.rubroCliente in :rubros" +
            " and g.tipoCarga in :tiposCarga" +
            " and (g.vehiculo.id in (select v.id from Vehiculo v" +
            " where lower(v.matricula) like :patron escape '\\')" +
            " or g.empresa.id in (select e.id from Empresa e" +
            " where cast(function('unaccent', lower(e.nombre)) as String)" +
            " like :patron escape '\\'))"
    )
    Page<Guia> todasConBusqueda(
        Collection<EstadoGuia> estados,
        Collection<Rubro> rubros,
        Collection<TipoCarga> tiposCarga,
        String patron,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /**
     * Guias asignadas al chofer con ese id de usuario, en alguno de esos
     * estados. Si empresaId no es null, solo las de esa empresa; si
     * fechaDesde no es null, solo las de ese dia en adelante. Sin alias en el
     * join fetch: Hibernate corre con JPQL estricto y lo rechaza. El cast es
     * para Postgres: el driver manda las fechas sin tipo y con null no puede
     * deducirlo ("could not determine data type of parameter").
     */
    @Query(
        "from Guia g join fetch g.chofer" +
            " where g.chofer.usuario.id = :usuarioId" +
            " and (:empresaId is null or g.empresa.id = :empresaId)" +
            " and g.estado in :estados" +
            " and (cast(:fechaDesde as LocalDate) is null" +
            " or g.fecha >= :fechaDesde)"
    )
    Page<Guia> deChofer(
        UUID usuarioId,
        UUID empresaId,
        Collection<EstadoGuia> estados,
        LocalDate fechaDesde,
        PageRequest pageRequest,
        Order<Guia> orden
    );

    /**
     * Guias del vehiculo cuyo viaje real pudo haber cubierto ese dia, para la
     * auditoria de tracking.
     */
    @Query(
        "from Guia g" +
            " where g.vehiculo.id = :vehiculoId and g.estado in :estados" +
            " and exists (" +
            "   select 1 from EventoInicio i where i.guia = g" +
            "     and i.timestamp < :finDia" +
            "     and (" +
            "       exists (" +
            "         select 1 from EventoFin f" +
            "           where f.guia = g and f.timestamp > :inicioDia" +
            "       )" +
            "       or (" +
            "         not exists (select 1 from EventoFin f where f.guia = g)" +
            "         and i.timestamp > :cotaMinimaSiEnCurso" +
            "       )" +
            "     )" +
            " )"
    )
    List<Guia> conViajeQueCubre(
        UUID vehiculoId,
        Collection<EstadoGuia> estados,
        Instant inicioDia,
        Instant finDia,
        Instant cotaMinimaSiEnCurso
    );

    /**
     * Matricula y nombre del chofer de esas guias, una fila por guia. No
     * llamar con la coleccion vacia.
     */
    @Query(
        "select new uy.carga.tse.logica.guia.AsignacionGuia(" +
            " g.id, v.matricula, u.nombre, u.apellido)" +
            " from Guia g left join g.vehiculo v left join g.chofer c" +
            " left join c.usuario u" +
            " where g.id in :ids"
    )
    List<AsignacionGuia> asignaciones(Collection<UUID> ids);

    /**
     * Guias de la empresa asignadas al chofer con ese id de usuario, en
     * alguno de esos estados, de la mas reciente a la mas vieja.
     */
    @Query(
        "from Guia g join fetch g.chofer" +
            " where g.chofer.usuario.id = :usuarioId" +
            " and g.empresa.id = :empresaId" +
            " and g.estado in :estados" +
            " order by g.fecha desc"
    )
    List<Guia> deChoferEnEmpresa(
        UUID usuarioId,
        UUID empresaId,
        Collection<EstadoGuia> estados
    );

    /**
     * Guias asignadas al vehiculo en alguno de esos estados, de la mas
     * reciente a la mas vieja.
     */
    @Query(
        "from Guia g left join fetch g.chofer" +
            " where g.vehiculo.id = :vehiculoId" +
            " and g.estado in :estados" +
            " order by g.fecha desc"
    )
    List<Guia> deVehiculo(UUID vehiculoId, Collection<EstadoGuia> estados);

    /**
     * Ids de usuario de los choferes que tienen alguna guia en la fecha, uno
     * por guia (de cualquier empresa: un chofer puede trabajar para varias).
     * Si guiaExcluida no es null no se cuenta esa guia (la que se esta
     * modificando).
     */
    @Query(
        "select c.usuario.id from Guia g join g.chofer c" +
            " where g.fecha = :fecha" +
            " and (:guiaExcluida is null or g.id <> :guiaExcluida)"
    )
    List<UUID> choferesConGuia(LocalDate fecha, UUID guiaExcluida);

    /**
     * Ids de los vehiculos que tienen alguna guia en la fecha, uno por guia
     * (se repite si tiene varias). Si guiaExcluida no es null no se cuenta
     * esa guia.
     */
    @Query(
        "select v.id from Guia g join g.vehiculo v where g.fecha = :fecha" +
            " and (:guiaExcluida is null or g.id <> :guiaExcluida)"
    )
    List<UUID> vehiculosConGuia(LocalDate fecha, UUID guiaExcluida);
}
