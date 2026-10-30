-- Quien presento el descargo (encargado) y quien resolvio (funcionario).
-- Nullable: los registros anteriores se completan desde la auditoria y los
-- que no tengan registro ahi quedan sin autor.

alter table descargos add column autor_id uuid;
alter table descargos add constraint fk_descargos_autor foreign key (autor_id) references usuarios;

alter table resoluciones add column autor_id uuid;
alter table resoluciones add constraint fk_resoluciones_autor foreign key (autor_id) references usuarios;

update descargos d
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = d.infraccion_id
  and a.accion = 'PRESENTACION_DESCARGO'
  and a.usuario_id is not null;

update resoluciones r
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = r.infraccion_id
  and a.accion in ('CONFIRMACION', 'DESESTIMACION')
  and a.usuario_id is not null;
