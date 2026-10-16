-- Ciclo de vida de las infracciones, notificaciones a las empresas y pista de
-- auditoria de solo agregado.

-- Idempotencia de la deteccion: un mismo hecho genera un unico caso. Las filas
-- que existan antes de esta migracion reciben una clave propia.
alter table infracciones add column clave_hecho varchar(255);
update infracciones set clave_hecho = 'LEGADO:' || id where clave_hecho is null;
alter table infracciones alter column clave_hecho set not null;
alter table infracciones add constraint uk_infracciones_clave_hecho unique (clave_hecho);

-- Plazo de descargo, fijado al detectar la infraccion
alter table infracciones add column limite_descargo timestamp(6) with time zone;

-- Bloqueo optimista
alter table infracciones add column version bigint not null default 0;

-- Bandeja de los funcionarios y listado por empresa
create index ix_infracciones_estado_creado on infracciones (estado, creado desc);
create index ix_infracciones_empresa_creado on infracciones (empresa_id, creado desc);

-- Un aviso por encargado y caso, y listado de los avisos de un encargado
alter table notificaciones add constraint uk_notificaciones_infraccion_encargado unique (infraccion_id, encargado_empresa_id);
create index ix_notificaciones_encargado on notificaciones (encargado_empresa_id, leida, timestamp desc);

-- Auditoria: accion como enum y transicion de estado que produjo
alter table auditorias_infraccion add constraint ck_auditorias_infraccion_accion check ((accion in ('DETECCION','PRESENTACION_DESCARGO','CONFIRMACION','DESESTIMACION')));
alter table auditorias_infraccion add column estado_anterior varchar(255) check ((estado_anterior in ('NOTIFICADA','EN_DESCARGO','DESESTIMADA','CONFIRMADA')));
alter table auditorias_infraccion add column estado_nuevo varchar(255) check ((estado_nuevo in ('NOTIFICADA','EN_DESCARGO','DESESTIMADA','CONFIRMADA')));
create index ix_auditorias_infraccion_infraccion on auditorias_infraccion (infraccion_id, timestamp);

-- Solo agregado: la base rechaza modificar o borrar registros de auditoria,
-- venga de la aplicacion o de cualquier otro cliente
create function auditorias_infraccion_solo_agregado() returns trigger
language plpgsql as $$
begin
    raise exception 'auditorias_infraccion es de solo agregado: % no permitido', tg_op;
end
$$;

create trigger tr_auditorias_infraccion_sin_cambios
    before update or delete on auditorias_infraccion
    for each row execute function auditorias_infraccion_solo_agregado();

create trigger tr_auditorias_infraccion_sin_truncate
    before truncate on auditorias_infraccion
    for each statement execute function auditorias_infraccion_solo_agregado();
