package uy.carga.tse.logica.nodo;

import jakarta.data.Sort;
import jakarta.data.page.Page;
import jakarta.data.page.PageRequest;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uy.carga.tse.datatypes.error.CodigoError;
import uy.carga.tse.datatypes.nodo.ConfiguracionNodosDto;
import uy.carga.tse.datatypes.nodo.CrearNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.DetalleNodoPerifericoDto;
import uy.carga.tse.datatypes.nodo.ModificarNodoPerifericoDto;
import uy.carga.tse.entidades.ConfiguracionSistema;
import uy.carga.tse.entidades.NodoPeriferico;
import uy.carga.tse.entidades.enums.EstadoNodoPeriferico;
import uy.carga.tse.entidades.enums.TipoNodoPeriferico;
import uy.carga.tse.logica.comun.Persistencia;
import uy.carga.tse.logica.comun.excepciones.ConflictoException;
import uy.carga.tse.logica.comun.excepciones.RecursoNoEncontradoException;
import uy.carga.tse.logica.comun.excepciones.ServicioNoDisponibleException;
import uy.carga.tse.logica.comun.excepciones.ValidacionNegocioException;
import uy.carga.tse.logica.configuracion.ConfiguracionRepositorio;
import uy.carga.tse.logica.tracking.ActividadProveedor;
import uy.carga.tse.logica.tracking.EventosTrackingRepositorio;

@Stateless
public class NodoPerifericoServicio implements NodoPerifericoServicioLocal {

    // Ventana para contar los eventos recientes de cada nodo de tracking
    static final Duration VENTANA_ACTIVIDAD = Duration.ofHours(1);

    // Largo de la columna ultimo_error
    static final int LARGO_ERROR = 500;

    private static final Logger log = LoggerFactory.getLogger(
        NodoPerifericoServicio.class
    );

    @Inject
    NodoPerifericoRepositorio nodoRepositorio;

    @Inject
    NodoPerifericoMapper nodoMapper;

    @Inject
    ConfiguracionRepositorio configuracionRepositorio;

    @Inject
    ClienteNodoTracking clienteTracking;

    @Inject
    EventosTrackingRepositorio eventosTracking;

    Clock reloj = Clock.systemUTC();

    @Override
    public Page<DetalleNodoPerifericoDto> listar(
        String tipo,
        PageRequest pageRequest,
        List<Sort<Object>> sorts
    ) {
        Page<NodoPeriferico> pagina =
            tipo == null || tipo.isBlank()
                ? nodoRepositorio.todos(
                      pageRequest,
                      Persistencia.orden(sorts)
                  )
                : nodoRepositorio.porTipo(
                      NodoPerifericoMapper.parsearTipo(tipo),
                      pageRequest,
                      Persistencia.orden(sorts)
                  );
        return Persistencia.mapear(pagina, this::aDetalle);
    }

    @Override
    public DetalleNodoPerifericoDto obtener(UUID id) {
        return aDetalle(buscar(id));
    }

    @Override
    public DetalleNodoPerifericoDto crear(CrearNodoPerifericoDto dto) {
        NodoPeriferico nodo = nodoMapper.aEntidad(dto);
        nodo.setNombre(dto.nombre().strip());
        nodo.setUrlApi(normalizarUrl(dto.urlApi()));
        verificarNombreLibre(nodo.getTipo(), nodo.getNombre(), null);
        NodoPeriferico creado = nodoRepositorio.insert(nodo);
        log.info(
            "Nodo periferico {} {} dado de alta ({})",
            creado.getTipo(),
            creado.getNombre(),
            creado.getUrlApi()
        );
        return aDetalle(creado);
    }

    @Override
    public DetalleNodoPerifericoDto modificar(
        UUID id,
        ModificarNodoPerifericoDto dto
    ) {
        NodoPeriferico nodo = buscar(id);
        String nombre = dto.nombre().strip();
        verificarNombreLibre(nodo.getTipo(), nombre, id);
        nodoMapper.actualizar(dto, nodo);
        nodo.setNombre(nombre);
        nodo.setUrlApi(normalizarUrl(dto.urlApi()));
        return aDetalle(nodoRepositorio.update(nodo));
    }

    @Override
    public void eliminar(UUID id) {
        NodoPeriferico nodo = buscar(id);
        nodoRepositorio.delete(nodo);
        log.info(
            "Nodo periferico {} {} eliminado",
            nodo.getTipo(),
            nodo.getNombre()
        );
    }

    // Sin transaccion: el pedido HTTP al nodo no se hace con una transaccion
    // abierta, y si falla el SIN_RESPUESTA tiene que quedar guardado aunque se
    // lance la excepcion (cada update del repositorio va en la suya)
    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public DetalleNodoPerifericoDto encender(UUID id) {
        return consultar(buscarDeTracking(id), clienteTracking::encender);
    }

    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public DetalleNodoPerifericoDto apagar(UUID id) {
        return consultar(buscarDeTracking(id), clienteTracking::apagar);
    }

    @Override
    @TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
    public DetalleNodoPerifericoDto verificar(UUID id) {
        return consultar(buscarDeTracking(id), clienteTracking::estado);
    }

    @Override
    public ConfiguracionNodosDto obtenerConfiguracion() {
        return new ConfiguracionNodosDto(
            configuracion().getIntervaloChequeoNodos().toSeconds()
        );
    }

    @Override
    public ConfiguracionNodosDto modificarConfiguracion(
        ConfiguracionNodosDto dto
    ) {
        ConfiguracionSistema configuracion = configuracion();
        configuracion.setIntervaloChequeoNodos(
            Duration.ofSeconds(dto.intervaloChequeoSegundos())
        );
        configuracionRepositorio.update(configuracion);
        log.info(
            "Intervalo de chequeo de nodos: {} s",
            dto.intervaloChequeoSegundos()
        );
        return dto;
    }

    /**
     * Hace el pedido al nodo y guarda lo que informo (o SIN_RESPUESTA si no
     * respondio, y en ese caso relanza la excepcion).
     */
    private DetalleNodoPerifericoDto consultar(
        NodoPeriferico nodo,
        Function<String, RespuestaNodoTracking> pedido
    ) {
        EstadoNodoPeriferico anterior = nodo.getEstado();
        nodo.setUltimoChequeo(reloj.instant());
        RespuestaNodoTracking respuesta;
        try {
            respuesta = pedido.apply(nodo.getUrlApi());
        } catch (ServicioNoDisponibleException e) {
            nodo.setEstado(EstadoNodoPeriferico.SIN_RESPUESTA);
            nodo.setUltimoError(recortar(e.getMessage()));
            nodoRepositorio.update(nodo);
            registrarCambio(nodo, anterior);
            throw e;
        }
        nodo.setEstado(respuesta.estado());
        // Si el nombre no coincide, los eventos que publica no se asocian a
        // este nodo (ultima actividad vacia): se avisa en la tabla
        nodo.setUltimoError(
            nodo.getNombre().equals(respuesta.nombre())
                ? null
                : recortar(
                      "El nodo informa el nombre '" +
                          respuesta.nombre() +
                          "', distinto del registrado: sus eventos llegan" +
                          " con ese proveedor"
                  )
        );
        NodoPeriferico actualizado = nodoRepositorio.update(nodo);
        registrarCambio(actualizado, anterior);
        return aDetalle(actualizado);
    }

    private static void registrarCambio(
        NodoPeriferico nodo,
        EstadoNodoPeriferico anterior
    ) {
        if (nodo.getEstado() != anterior) {
            log.info(
                "Nodo de tracking {}: {} -> {}{}",
                nodo.getNombre(),
                anterior,
                nodo.getEstado(),
                nodo.getUltimoError() == null
                    ? ""
                    : " (" + nodo.getUltimoError() + ")"
            );
        }
    }

    private DetalleNodoPerifericoDto aDetalle(NodoPeriferico nodo) {
        return nodoMapper.aDetalle(nodo, actividad(nodo));
    }

    // Si Mongo no responde, el listado sale igual, sin la actividad
    private ActividadProveedor actividad(NodoPeriferico nodo) {
        if (nodo.getTipo() != TipoNodoPeriferico.TRACKING) {
            return null;
        }
        try {
            return eventosTracking.actividad(
                nodo.getNombre(),
                reloj.instant().minus(VENTANA_ACTIVIDAD)
            );
        } catch (RuntimeException e) {
            log.warn(
                "No se pudo leer la actividad del nodo {}: {}",
                nodo.getNombre(),
                e.getMessage()
            );
            return null;
        }
    }

    private NodoPeriferico buscar(UUID id) {
        return nodoRepositorio
            .findById(id)
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.NODO_PERIFERICO_NO_ENCONTRADO,
                    "No existe el nodo periferico " + id
                )
            );
    }

    private NodoPeriferico buscarDeTracking(UUID id) {
        NodoPeriferico nodo = buscar(id);
        if (nodo.getTipo() != TipoNodoPeriferico.TRACKING) {
            throw new ValidacionNegocioException(
                CodigoError.NODO_PERIFERICO_ACCION_NO_SOPORTADA,
                "Solo los nodos de tracking se pueden encender, apagar o" +
                    " consultar"
            );
        }
        return nodo;
    }

    private void verificarNombreLibre(
        TipoNodoPeriferico tipo,
        String nombre,
        UUID excepto
    ) {
        nodoRepositorio
            .buscar(tipo, nombre)
            .filter(otro -> !otro.getId().equals(excepto))
            .ifPresent(otro -> {
                throw new ConflictoException(
                    CodigoError.NODO_PERIFERICO_DUPLICADO,
                    "Ya hay un nodo de " + tipo + " llamado " + nombre
                );
            });
    }

    private ConfiguracionSistema configuracion() {
        return configuracionRepositorio
            .actual()
            .orElseThrow(() ->
                new RecursoNoEncontradoException(
                    CodigoError.CONFIGURACION_NO_ENCONTRADA,
                    "La configuracion del sistema no esta cargada"
                )
            );
    }

    /**
     * URL base de la API, sin barra final. Se acepta http para desarrollo;
     * en un despliegue real tiene que ser https (R07).
     */
    static String normalizarUrl(String url) {
        String limpia = url.strip();
        while (limpia.endsWith("/")) {
            limpia = limpia.substring(0, limpia.length() - 1);
        }
        URI uri;
        try {
            uri = new URI(limpia);
        } catch (URISyntaxException e) {
            throw urlInvalida(url);
        }
        String esquema = uri.getScheme();
        if (
            !("http".equalsIgnoreCase(esquema) ||
                "https".equalsIgnoreCase(esquema)) ||
            uri.getHost() == null ||
            uri.getQuery() != null ||
            uri.getFragment() != null
        ) {
            throw urlInvalida(url);
        }
        return limpia;
    }

    private static ValidacionNegocioException urlInvalida(String url) {
        return new ValidacionNegocioException(
            CodigoError.URL_NODO_INVALIDA,
            "La URL de la API tiene que ser http(s)://host[:puerto][/ruta]: " +
                url
        );
    }

    private static String recortar(String texto) {
        if (texto == null || texto.length() <= LARGO_ERROR) {
            return texto;
        }
        return texto.substring(0, LARGO_ERROR);
    }
}
