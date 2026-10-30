-- La pista de auditoria deja de guardar el fundamento. El texto del descargo
-- y el de la resolucion siguen en sus tablas (descargos, resoluciones). El
-- trigger de solo agregado es por fila (update/delete) y no impide el DDL.

alter table auditorias_infraccion drop column fundamento;
