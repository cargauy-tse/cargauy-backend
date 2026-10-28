-- Las infracciones recurrentes se relacionan con las infracciones que se
-- contaron para detectarlas, en lugar de guardarlas en la evidencia. Cada
-- infraccion cuenta para una sola recurrente: la siguiente del mismo tipo
-- necesita otras tantas infracciones sin recurrente.

alter table infracciones add column infraccion_recurrente_id uuid references infracciones_recurrentes;
create index ix_infracciones_recurrente on infracciones (infraccion_recurrente_id);

-- Las recurrentes ya detectadas pasan las infracciones de su evidencia a la
-- relacion
update infracciones i set infraccion_recurrente_id = r.id
from infracciones_recurrentes r
cross join lateral jsonb_array_elements_text(r.evidencia -> 'infracciones') e(infraccion_id)
where i.id = e.infraccion_id::uuid and i.infraccion_recurrente_id is null;

alter table infracciones_recurrentes drop column evidencia;

-- Ya no se busca la ultima recurrente de la empresa por tipo dentro del
-- periodo
drop index ix_infracciones_recurrentes_empresa_tipo_fecha;
