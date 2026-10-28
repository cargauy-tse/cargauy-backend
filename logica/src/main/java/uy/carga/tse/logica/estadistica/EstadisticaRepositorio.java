package uy.carga.tse.logica.estadistica;

import jakarta.data.repository.DataRepository;
import jakarta.data.repository.Query;
import jakarta.data.repository.Repository;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.enums.EstadoGuia;
import uy.carga.tse.entidades.enums.EstadoInfraccion;

/**
 * Consultas de la informacion publica. Agrupan por empresa (ademas de la
 * dimension) para que el servicio pueda contar empresas distintas por celda y
 * aplicar el umbral de agregacion; los ids no salen de la capa de logica.
 */
@Transactional
@Repository
public interface EstadisticaRepositorio extends DataRepository<Empresa, UUID> {
    /** Empresas activas con su permiso y el total de sus vehiculos. */
    @Query(
        "select new uy.carga.tse.logica.estadistica.FilaEmpresaPublica(" +
            " e.id, e.rubro, p.fechaVencimiento, count(v), sum(v.capacidad))" +
            " from Empresa e left join e.permiso p left join e.vehiculos v" +
            " where e.fechaBaja is null" +
            " group by e.id, e.rubro, p.fechaVencimiento"
    )
    List<FilaEmpresaPublica> empresasActivas();

    /**
     * Guias en ese estado con fecha entre desde y hasta (inclusive), por
     * empresa, dia y tipo de carga. Incluye las de empresas dadas de baja: el
     * viaje se hizo igual.
     */
    @Query(
        "select new uy.carga.tse.logica.estadistica.FilaViajePublica(" +
            " e.id, g.fecha, g.tipoCarga, count(g), sum(g.pesoCarga))" +
            " from Guia g join g.empresa e" +
            " where g.estado = :estado" +
            " and g.fecha >= :desde and g.fecha <= :hasta" +
            " group by e.id, g.fecha, g.tipoCarga"
    )
    List<FilaViajePublica> viajes(
        EstadoGuia estado,
        LocalDate desde,
        LocalDate hasta
    );

    /** Infracciones en ese estado creadas desde ese momento, por empresa y tipo. */
    @Query(
        "select new uy.carga.tse.logica.estadistica.FilaInfraccionPublica(" +
            " e.id, i.tipo, count(i))" +
            " from Infraccion i join i.empresa e" +
            " where i.estado = :estado and i.creado >= :desde" +
            " group by e.id, i.tipo"
    )
    List<FilaInfraccionPublica> infracciones(
        EstadoInfraccion estado,
        Instant desde
    );
}
