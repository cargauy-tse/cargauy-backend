-- Infracciones recurrentes (DA014, CU "Verificar infracciones recurrentes")

create table infracciones_recurrentes (
    id uuid not null,
    tipo varchar(255) not null check ((tipo in ('EXCESO_DE_CARGA_RECURRENTE','VEHICULO_SIN_HABILITACION_VIGENTE_RECURRENTE','VIAJE_SIN_GUIA_RECURRENTE','DESVIO_DE_RUTA_RECURRENTE','EVENTO_NO_NOTIFICADO_RECURRENTE','SECUENCIA_DE_EVENTOS_IMPOSIBLE_RECURRENTE'))),
    fecha timestamp(6) with time zone not null,
    evidencia jsonb,
    empresa_id uuid not null references empresas,
    creado timestamp(6) with time zone not null,
    actualizado timestamp(6) with time zone not null,
    primary key (id)
);

-- Si la empresa ya tiene una recurrente del tipo dentro del periodo
create index ix_infracciones_recurrentes_empresa_tipo_fecha on infracciones_recurrentes (empresa_id, tipo, fecha desc);

-- Listado de los funcionarios, de la mas reciente a la mas vieja
create index ix_infracciones_recurrentes_fecha on infracciones_recurrentes (fecha desc);

-- Conteo de las confirmadas de la empresa por tipo dentro del periodo
create index ix_infracciones_empresa_tipo_estado_creado on infracciones (empresa_id, tipo, estado, creado);

-- La pista de auditoria registra tambien la creacion de las recurrentes: cada
-- registro es de una infraccion o de una recurrente, nunca de las dos. Agregar
-- columnas y constraints no dispara el trigger de solo agregado (es por fila)
alter table auditorias_infraccion alter column infraccion_id drop not null;
alter table auditorias_infraccion add column infraccion_recurrente_id uuid references infracciones_recurrentes;
alter table auditorias_infraccion add constraint ck_auditorias_infraccion_origen check (((infraccion_id is null) <> (infraccion_recurrente_id is null)));
create index ix_auditorias_infraccion_recurrente on auditorias_infraccion (infraccion_recurrente_id, timestamp);

alter table auditorias_infraccion drop constraint ck_auditorias_infraccion_accion;
alter table auditorias_infraccion add constraint ck_auditorias_infraccion_accion check ((accion in ('DETECCION','PRESENTACION_DESCARGO','CONFIRMACION','DESESTIMACION','DETECCION_RECURRENTE')));
