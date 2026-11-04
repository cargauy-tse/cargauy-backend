-- Varios nodos de balanzas: la auditoria de pesajes consulta a los que
-- responden y lleva por separado hasta donde audito cada uno. Si un nodo esta
-- caido, su marca no avanza y cuando vuelve se le piden los dias que faltaron
-- (ver AuditoriaPesaje). Null = nunca se audito: la primera corrida va
-- AUDITORIA_PESAJE_DIAS_INICIALES hacia atras.
alter table nodos_perifericos
    add column ultima_auditoria_pesaje timestamp(6) with time zone;

-- Los nodos de balanzas que ya existian arrancan desde la ultima corrida de
-- la auditoria (hasta ahora era una sola marca para todo el sistema)
update nodos_perifericos
set ultima_auditoria_pesaje = (
    select ultima_ejecucion from ejecuciones_tareas
    where nombre = 'AUDITORIA_PESAJE'
)
where tipo = 'BALANZAS';
