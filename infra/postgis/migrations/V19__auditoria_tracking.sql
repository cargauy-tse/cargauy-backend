-- Soporte para el job AuditoriaTrackingJob (CU "Auditar evento de tracking")

-- Igual que la auditoria de pesajes (migracion ejecuciones_tareas): sin
-- ultima ejecucion, la primera corrida audita la ventana por defecto (ver
-- AuditoriaTrackingJob)
insert into ejecuciones_tareas (nombre) values ('AUDITORIA_TRACKING');

-- Matriculas con eventos de tracking que no corresponden a ningun vehiculo
-- registrado: no generan infraccion (no hay empresa a quien asociarla),
-- quedan aca para revision manual
create table matriculas_no_identificadas (
    id uuid not null,
    matricula varchar(255) not null unique,
    primera_vez_vista timestamp(6) with time zone not null,
    ultima_vez_vista timestamp(6) with time zone not null,
    cantidad_eventos bigint not null,
    revisada boolean not null default false,
    creado timestamp(6) with time zone not null,
    actualizado timestamp(6) with time zone not null,
    primary key (id)
);
