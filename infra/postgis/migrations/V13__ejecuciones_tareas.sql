-- Estado de las tareas periodicas que necesitan recordar hasta donde llegaron
-- y no correr en dos instancias del nucleo a la vez (AC06). Una fila por tarea.
--   ultima_ejecucion: inicio de la ultima corrida que termino bien; la
--     siguiente retoma desde ahi
--   bloqueada_hasta: arriendo de la instancia que esta corriendo la tarea. Si
--     la instancia se cae sin liberarlo, vence solo y otra la puede tomar
create table ejecuciones_tareas (
    nombre varchar(100) not null primary key,
    ultima_ejecucion timestamp(6) with time zone,
    bloqueada_hasta timestamp(6) with time zone
);

-- Auditoria de eventos de pesaje (caso de uso 3.4.6): sin ultima ejecucion,
-- la primera corrida audita los ultimos dias (ver AuditoriaPesaje)
insert into ejecuciones_tareas (nombre) values ('AUDITORIA_PESAJE');
