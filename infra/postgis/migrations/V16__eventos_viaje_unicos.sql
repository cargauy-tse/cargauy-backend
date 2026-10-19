-- Un unico inicio y un unico fin por guia. La logica lo chequea antes de
-- insertar; los indices son la ultima barrera ante dos altas simultaneas (ej.
-- el fin del chofer y el fin automatico).
create unique index uk_eventos_viaje_inicio on eventos_viaje (guia_id) where tipo_evento = 'INICIO';
create unique index uk_eventos_viaje_fin on eventos_viaje (guia_id) where tipo_evento = 'FIN';

-- Eventos de una guia en orden cronologico (fiscalizacion)
create index ix_eventos_viaje_guia_timestamp on eventos_viaje (guia_id, timestamp);
