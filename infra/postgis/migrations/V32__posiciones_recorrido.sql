-- Recorrido real de cada guia: copia de las posiciones de tracking (Mongo)
-- entre el inicio y el fin del viaje, que guarda la auditoria de ruta. Se
-- reemplaza en cada auditoria, asi que siempre corresponde al fin vigente.
-- geography para que ST_Distance contra rutas_guia.trazado mida en metros.
create table posiciones_recorrido (
    guia_id uuid not null references guias (id) on delete cascade,
    timestamp timestamp(6) with time zone not null,
    ubicacion geography(Point, 4326) not null,
    primary key (guia_id, timestamp)
);
