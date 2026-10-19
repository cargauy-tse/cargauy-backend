-- Baja logica de empresas: null = activa; con valor = momento de la baja.
-- Antes se borraba la fila, perdiendo sus guias e infracciones.
alter table empresas add column fecha_baja timestamp(6) with time zone;
