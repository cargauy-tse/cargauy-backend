package uy.carga.tse.logica.infraccion;

import jakarta.annotation.Resource;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Asynchronous;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.infraccion.ResumenInfraccionRecurrenteDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.Empresa;
import uy.carga.tse.entidades.Infraccion;
import uy.carga.tse.entidades.InfraccionRecurrente;
import uy.carga.tse.entidades.enums.EstadoInfraccion;
import uy.carga.tse.entidades.enums.Roles;
import uy.carga.tse.entidades.enums.TipoInfraccionRecurrente;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.AccesoDenegadoException;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.empresa.EmpresaRepositorio;

@Stateless
public class InfraccionRecurrenteServicio
    implements InfraccionRecurrenteServicioLocal
{

    private static final Logger log = LoggerFactory.getLogger(
        InfraccionRecurrenteServicio.class
    );

    @Inject
    InfraccionRecurrenteRepositorio recurrenteRepositorio;

    @Inject
    InfraccionRepositorio infraccionRepositorio;

    @Inject
    AuditoriaInfraccionRepositorio auditoriaRepositorio;

    @Inject
    EmpresaRepositorio empresaRepositorio;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    InfraccionRecurrenteMapper recurrenteMapper;

    @Resource
    SessionContext contexto;

    Clock reloj = Clock.systemUTC();

    @Asynchronous
    @Override
    public void verificar(UUID infraccionId) {
        try {
            verificarInfraccion(infraccionId);
        } catch (RuntimeException e) {
            contexto.setRollbackOnly();
            log.warn(
                "Fallo la verificacion de infracciones recurrentes de la" +
                    " infraccion {}: {}",
                infraccionId,
                e.getMessage(),
                e
            );
        }
    }

    @Override
    public Page<ResumenInfraccionRecurrenteDto> listar(
        String tipo,
        UUID empresaId,
        PageRequest pageRequest
    ) {
        if (!contexto.isCallerInRole(Roles.FUNCIONARIO)) {
            throw new AccesoDenegadoException(
                CodigoError.OPERACION_NO_PERMITIDA,
                "Solo los funcionarios pueden fiscalizar infracciones"
            );
        }
        Page<FilaInfraccionRecurrente> pagina = recurrenteRepositorio.listado(
            recurrenteMapper.parsearTipo(tipo),
            empresaId,
            pageRequest
        );
        Map<UUID, List<UUID>> infracciones = pagina.content().isEmpty()
            ? Map.of()
            : infraccionRepositorio
                  .deRecurrentes(
                      pagina
                          .content()
                          .stream()
                          .map(FilaInfraccionRecurrente::id)
                          .toList()
                  )
                  .stream()
                  .collect(
                      Collectors.groupingBy(
                          InfraccionDeRecurrente::recurrenteId,
                          Collectors.mapping(
                              InfraccionDeRecurrente::infraccionId,
                              Collectors.toList()
                          )
                      )
                  );
        return Persistencia.mapear(pagina, fila ->
            recurrenteMapper.aResumen(
                fila,
                infracciones.getOrDefault(fila.id(), List.of())
            )
        );
    }

    private void verificarInfraccion(UUID infraccionId) {
        Optional<Infraccion> encontrada = infraccionRepositorio.conDetalle(
            infraccionId
        );
        if (
            encontrada.isEmpty() ||
            encontrada.get().getEstado() != EstadoInfraccion.CONFIRMADA
        ) {
            log.debug(
                "Infraccion {} inexistente o no confirmada: no se verifica" +
                    " recurrencia",
                infraccionId
            );
            return;
        }
        Infraccion infraccion = encontrada.get();
        Empresa empresa = infraccion.getEmpresa();
        TipoInfraccionRecurrente tipo = TipoInfraccionRecurrente.de(
            infraccion.getTipo()
        );

        Optional<ConfiguracionSistema> configuracion =
            configuracionRepositorio.actual();
        if (configuracion.isEmpty()) {
            log.warn(
                "Sin configuracion: no se verifica la recurrencia de la" +
                    " infraccion {}",
                infraccionId
            );
            return;
        }
        int minimo = configuracion.get().getCantidadInfraccionesRecurrentes();
        Duration periodo = configuracion.get().getPeriodoInfraccionRecurrente();
        Instant ahora = reloj.instant();
        Instant desde = ahora.minus(periodo);

        empresaRepositorio.bloquear(empresa.getId());

        List<UUID> libres = infraccionRepositorio.idsSinRecurrente(
            empresa.getId(),
            tipo.getTipos(),
            EstadoInfraccion.CONFIRMADA,
            desde
        );
        if (libres.size() < minimo) {
            log.debug(
                "Empresa {}: {} infracciones confirmadas sin recurrente para" +
                    " {} (minimo {})",
                empresa.getId(),
                libres.size(),
                tipo,
                minimo
            );
            return;
        }
        List<UUID> contadas = libres.subList(0, minimo);

        InfraccionRecurrente recurrente = new InfraccionRecurrente();
        recurrente.setTipo(tipo);
        recurrente.setFecha(ahora);
        recurrente.setEmpresa(empresa);
        recurrente = recurrenteRepositorio.insert(recurrente);
        int asociadas = infraccionRepositorio.asociarARecurrente(
            recurrente,
            contadas,
            ahora
        );
        if (asociadas != contadas.size()) {
            throw new ConflictoException(
                CodigoError.INFRACCION_MODIFICADA,
                "Se asociaron " +
                    asociadas +
                    " de " +
                    contadas.size() +
                    " infracciones a la recurrente: otra operacion las" +
                    " modifico"
            );
        }

        auditoriaRepositorio.registrarRecurrente(
            recurrente,
            "Detectada automaticamente: " +
                tipo +
                ". Se contaron " +
                contadas.size() +
                " infracciones confirmadas de los ultimos " +
                periodo.toDays() +
                " dias que no se habian contado para otra recurrente",
            ahora
        );
        log.info(
            "Infraccion recurrente {} detectada ({}, empresa {}, {}" +
                " infracciones)",
            recurrente.getId(),
            tipo,
            empresa.getId(),
            contadas.size()
        );
    }
}
