-- Borra los datos de volumen que genera volumen.sql (y nada mas).
--
-- Se identifican por marcas que el seed y los datos reales no usan:
--   empresas:  numero de 12 digitos que empieza con 9 y nombre 'Perf %'
--   usuarios:  email @carga.test
--   vehiculos: matricula ZP + digitos (Z no es letra de departamento)
--
-- Uso (Git Bash, desde cargauy-backend):
--   docker compose exec -T postgis sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < perf/datos/limpiar.sql

begin;

-- Varias claves foraneas no tienen indice del lado que referencia: sin
-- estos, cada fila borrada de vehiculos, choferes o encargados recorre
-- guias/infracciones enteras (minutos con 250.000 guias). Se crean solo para
-- el borrado y se sacan al final de la transaccion.
create index perf_tmp_guias_vehiculo on guias (vehiculo_id);
create index perf_tmp_guias_chofer on guias (chofer_id);
create index perf_tmp_guias_empresa on guias (empresa_id);
create index perf_tmp_vehiculos_empresa on vehiculos (empresa_id);
create index perf_tmp_infracciones_vehiculo on infracciones (vehiculo_id);
create index perf_tmp_choferes_empresas_empresa on choferes_empresas (empresa_id);
create index perf_tmp_encargados_empresas_encargado on encargados_empresa_empresas (encargado_empresa_id);
create index perf_tmp_descargos_autor on descargos (autor_id);
create index perf_tmp_resoluciones_autor on resoluciones (autor_id);
create index perf_tmp_auditorias_usuario on auditorias_infraccion (usuario_id);

create temp table perf_borrar_empresas on commit drop as
select id from empresas where numero like '9%' and nombre like 'Perf %';

create temp table perf_borrar_infracciones on commit drop as
select id from infracciones
where empresa_id in (select id from perf_borrar_empresas);

-- La pista de auditoria es de solo agregado (AC19): sus triggers rechazan
-- update y delete. Para borrar las filas de prueba se desactivan solo durante
-- esta transaccion (hace falta ser duenio de la tabla).
create temp table perf_borrar_recurrentes on commit drop as
select id from infracciones_recurrentes
where empresa_id in (select id from perf_borrar_empresas);

alter table auditorias_infraccion disable trigger user;
delete from auditorias_infraccion
where infraccion_id in (select id from perf_borrar_infracciones)
    or infraccion_recurrente_id in (select id from perf_borrar_recurrentes);
alter table auditorias_infraccion enable trigger user;

delete from notificaciones
where infraccion_id in (select id from perf_borrar_infracciones);
delete from descargos
where infraccion_id in (select id from perf_borrar_infracciones);
delete from resoluciones
where infraccion_id in (select id from perf_borrar_infracciones);
delete from infracciones where id in (select id from perf_borrar_infracciones);
-- Las que haya creado el job de recurrentes si la prueba confirmo infracciones
delete from infracciones_recurrentes where id in (select id from perf_borrar_recurrentes);

delete from eventos_viaje
where guia_id in (
    select id from guias where empresa_id in (select id from perf_borrar_empresas)
);
delete from guias where empresa_id in (select id from perf_borrar_empresas);

delete from permisos_nacionales_circulacion
where vehiculo_id in (
    select id from vehiculos where empresa_id in (select id from perf_borrar_empresas)
);
delete from inspecciones_tecnicas_vehiculares
where vehiculo_id in (
    select id from vehiculos where empresa_id in (select id from perf_borrar_empresas)
);
delete from vehiculos where empresa_id in (select id from perf_borrar_empresas);
delete from permisos where empresa_id in (select id from perf_borrar_empresas);

delete from choferes_empresas
where empresa_id in (select id from perf_borrar_empresas);
delete from encargados_empresa_empresas
where empresa_id in (select id from perf_borrar_empresas);
delete from empresas where id in (select id from perf_borrar_empresas);

delete from choferes
where usuario_id in (select id from usuarios where email like '%@carga.test');
delete from encargados_empresa
where usuario_id in (select id from usuarios where email like '%@carga.test');
delete from funcionarios
where usuario_id in (select id from usuarios where email like '%@carga.test');
delete from usuarios where email like '%@carga.test';

-- Matriculas ZP que la auditoria de tracking haya visto sin vehiculo
delete from matriculas_no_identificadas where matricula ~ '^ZP[0-9]+$';

drop index perf_tmp_guias_vehiculo;
drop index perf_tmp_guias_chofer;
drop index perf_tmp_guias_empresa;
drop index perf_tmp_vehiculos_empresa;
drop index perf_tmp_infracciones_vehiculo;
drop index perf_tmp_choferes_empresas_empresa;
drop index perf_tmp_encargados_empresas_encargado;
drop index perf_tmp_descargos_autor;
drop index perf_tmp_resoluciones_autor;
drop index perf_tmp_auditorias_usuario;

commit;
