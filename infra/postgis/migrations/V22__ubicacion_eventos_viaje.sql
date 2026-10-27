-- Donde ocurrio cada evento del viaje, segun el dispositivo del chofer.
-- Opcional: el dispositivo puede no tenerla, y el fin automatico no la tiene.
alter table eventos_viaje add column ubicacion geography(Point, 4326);
