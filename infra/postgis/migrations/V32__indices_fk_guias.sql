-- Indices de las claves foraneas de guias (Postgres no los crea solo)

-- Listado de guias de una empresa y busqueda por nombre de empresa
create index ix_guias_empresa_id on guias (empresa_id);

-- Guias de un vehiculo y busqueda por matricula
create index ix_guias_vehiculo_id on guias (vehiculo_id);

-- Guias de un chofer (app movil)
create index ix_guias_chofer_id on guias (chofer_id);
