-- Indices para las consultas del dashboard de autoridades (DashboardConsultas)

-- Viajes finalizados por fecha
create index ix_guias_estado_fecha on guias (estado, fecha);

-- Filtro por zona: ST_DWithin sobre origen o destino
create index ix_guias_ubicacion_origen on guias using gist (ubicacion_origen);
create index ix_guias_ubicacion_destino on guias using gist (ubicacion_destino);

-- Infracciones detectadas en un periodo, de cualquier estado
create index ix_infracciones_creado on infracciones (creado);
