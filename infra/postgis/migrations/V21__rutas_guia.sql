-- Ruta esperada de cada guia, calculada con Google Routes API al crearla o
-- modificarla en el frontoffice. Tabla aparte (1 a 1) para que los listados de
-- guias no carguen el trazado. geography para que ST_Distance y ST_DWithin
-- contra un evento de tracking midan en metros (deteccion de desvios). Las
-- guias anteriores a esta migracion no tienen ruta.
create table rutas_guia (
    guia_id uuid not null references guias (id) on delete cascade,
    trazado geography(LineString, 4326) not null,
    -- Distancia de manejo segun Google (distanceMeters / 1000)
    distancia_km numeric(10, 3) not null check (distancia_km >= 0),
    duracion_segundos integer not null check (duracion_segundos >= 0),
    calculada timestamp(6) with time zone not null,
    primary key (guia_id)
);

create index rutas_guia_trazado_idx on rutas_guia using gist (trazado);
