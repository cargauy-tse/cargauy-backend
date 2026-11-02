-- Nodos perifericos que dan de alta los administradores (pagina de nodos
-- del backoffice). Por ahora solo los de tracking tienen comportamiento: el
-- nucleo los enciende, los apaga y consulta su estado por su API de control
-- (ver MonitorNodosPerifericos). El tipo deja lugar para registrar despues
-- los de balanzas y la PDI en la misma tabla.

create table nodos_perifericos (
    id uuid not null,
    tipo varchar(255) not null check (tipo in ('TRACKING','BALANZAS','PDI')),
    -- Para los de tracking, tiene que coincidir con el campo proveedor de
    -- los eventos que publica el nodo
    nombre varchar(100) not null,
    url_api varchar(500) not null,
    estado varchar(255) not null check (estado in ('DESCONOCIDO','ENCENDIDO','APAGADO','SIN_RESPUESTA')),
    ultimo_chequeo timestamp(6) with time zone,
    ultimo_error varchar(500),
    creado timestamp(6) with time zone not null,
    actualizado timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_nodos_perifericos_tipo_nombre unique (tipo, nombre)
);

-- Cada cuanto se consulta el estado de cada nodo; lo edita el administrador.
-- Duration se guarda en nanosegundos, como el resto de los periodos de esta
-- tabla. Por defecto, 60 s
alter table configuraciones_sistema
    add column intervalo_chequeo_nodos numeric(21,0) not null default 60000000000;

-- Chequeo de estado de los nodos: una sola instancia del nucleo a la vez
insert into ejecuciones_tareas (nombre) values ('MONITOR_NODOS_PERIFERICOS');
