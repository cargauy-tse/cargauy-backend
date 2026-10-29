-- Outbox de los mensajes que la logica publica en Kafka (ver
-- PublicadorMensajes). Cada fila se inserta en la misma transaccion que el
-- cambio que la origina y se borra despues de publicarla.

create table mensajes_salientes (
    id uuid not null,
    topico varchar(255) not null,
    clave varchar(255) not null,
    valor text not null,
    creado timestamp(6) with time zone not null,
    actualizado timestamp(6) with time zone not null,
    primary key (id)
);

-- Se publican en orden de creacion
create index ix_mensajes_salientes_creado on mensajes_salientes (creado);

-- Publicacion de la outbox: una sola instancia del nucleo la corre a la vez
insert into ejecuciones_tareas (nombre) values ('PUBLICACION_MENSAJES');
