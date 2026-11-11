-- Datos de volumen para la prueba de performance (seccion 4.3 de la letra).
--
-- Con el seed de desarrollo la base tiene ~30 empresas y ~350 guias: con eso
-- cualquier consulta responde rapido y la prueba no dice nada. Este script
-- agrega un volumen parecido al estimado en DA013 (25.000 vehiculos de
-- carga) para que los tiempos medidos se parezcan a los de produccion.
--
-- Valores por defecto (se cambian con -v nombre=valor):
--   empresas=1000               empresas de transporte
--   vehiculos_por_empresa=25    -> 25.000 vehiculos (DA013)
--   choferes_por_empresa=10     -> 10.000 choferes
--   guias_por_vehiculo=10       -> 250.000 guias en los ultimos 12 meses
--   infracciones_cada_mil=50    -> 5 % de las guias con una infraccion
--
-- No es la historia completa de un anio real (serian millones de guias): es
-- una escala que entra en un equipo de desarrollo y en Elastic Cloud. Con
-- -v guias_por_vehiculo=40 se aproxima mejor si la maquina lo aguanta.
--
-- Marcas (ver limpiar.sql): empresas numero 9xxxxxxxxxxx y nombre 'Perf %',
-- usuarios @carga.test (encargados CI 90xxxxxx, choferes CI 91xxxxxx),
-- vehiculos ZPnnnnn. sistema-tracking/perf usa las mismas matriculas ZP, asi
-- los eventos de tracking de la prueba son de vehiculos registrados.
--
-- Se carga con perf/datos/cargar.sh, despues de infra/seed/seed.sh. Ese
-- script corre antes limpiar.sql, asi se puede repetir.

\if :{?empresas}
\else
\set empresas 1000
\endif
\if :{?vehiculos_por_empresa}
\else
\set vehiculos_por_empresa 25
\endif
\if :{?choferes_por_empresa}
\else
\set choferes_por_empresa 10
\endif
\if :{?guias_por_vehiculo}
\else
\set guias_por_vehiculo 10
\endif
\if :{?infracciones_cada_mil}
\else
\set infracciones_cada_mil 50
\endif

\timing on

begin;

-- Si quedan datos de una corrida anterior, no seguir: cargar.sh corre antes
-- limpiar.sql
do $$
begin
    if exists (select 1 from empresas where numero like '9%' and nombre like 'Perf %') then
        raise exception 'Ya hay datos de volumen: correr antes perf/datos/limpiar.sql (cargar.sh lo hace)';
    end if;
end $$;

-- Semilla fija: dos corridas con los mismos parametros generan la misma
-- distribucion (los uuid si cambian)
select setseed(0.42);

-- Localidades con su ubicacion, para origen y destino de las guias
create temp table perf_ciudades (n int primary key, nombre text, lon float8, lat float8)
on commit drop;
insert into perf_ciudades values
    (0, 'Montevideo', -56.1645, -34.9011),
    (1, 'Paysandú', -58.0756, -32.3214),
    (2, 'Salto', -57.9645, -31.3833),
    (3, 'Rivera', -55.5508, -30.9053),
    (4, 'Tacuarembó', -55.9833, -31.7333),
    (5, 'Colonia del Sacramento', -57.8400, -34.4626),
    (6, 'Fray Bentos', -58.3036, -33.1325),
    (7, 'Durazno', -56.5236, -33.3806),
    (8, 'Melo', -54.1675, -32.3703),
    (9, 'Nueva Palmira', -58.4167, -33.8833),
    (10, 'Mercedes', -58.0300, -33.2524),
    (11, 'Maldonado', -54.9500, -34.9000);

\echo 'Empresas, permisos y encargados'
create temp table perf_empresas on commit drop as
select
    i,
    gen_random_uuid() as id,
    (array['AGROPECUARIO', 'ALIMENTOS', 'COMBUSTIBLES', 'CONSTRUCCION', 'FORESTAL', 'OTRO'])[1 + i % 6] as rubro,
    now() - (random() * interval '3 years') as creado
from generate_series(1, :empresas) as i;

insert into empresas (id, direccion, nombre, numero, razon_social, rubro, creado, actualizado)
select
    id,
    'Ruta ' || (1 + i % 30) || ' km ' || (i % 400),
    'Perf Transportes ' || lpad(i::text, 5, '0'),
    '9' || lpad(i::text, 11, '0'),
    'Perf Transportes ' || lpad(i::text, 5, '0') || ' S.A.',
    rubro,
    creado,
    creado
from perf_empresas;

-- Un permiso por empresa: 85 % vigente, 15 % vencido
insert into permisos (empresa_id, id, codigo_validacion, fecha_vencimiento, creado, actualizado)
select
    id,
    gen_random_uuid(),
    'PRF-' || lpad(i::text, 6, '0'),
    case when random() < 0.85
        then current_date + (30 + random() * 700)::int
        else current_date - (1 + random() * 300)::int
    end,
    creado,
    creado
from perf_empresas;

create temp table perf_encargados on commit drop as
select i, gen_random_uuid() as usuario_id, gen_random_uuid() as encargado_id, id as empresa_id
from perf_empresas;

insert into usuarios (fecha_nacimiento, id, apellido, ci, contrasenia, email, nombre, creado, actualizado)
select
    date '1970-01-01' + (i % 9000),
    usuario_id,
    'Encargado ' || i,
    '90' || lpad(i::text, 6, '0'),
    null,
    'perf.encargado.' || i || '@carga.test',
    'Perf',
    now(),
    now()
from perf_encargados;

insert into encargados_empresa (id, usuario_id, creado, actualizado)
select encargado_id, usuario_id, now(), now() from perf_encargados;

insert into encargados_empresa_empresas (empresa_id, encargado_empresa_id)
select empresa_id, encargado_id from perf_encargados;

\echo 'Choferes'
create temp table perf_choferes on commit drop as
select
    e.i as empresa_i,
    c as k,
    (e.i - 1) * :choferes_por_empresa + c as n,
    gen_random_uuid() as usuario_id,
    gen_random_uuid() as chofer_id,
    e.id as empresa_id
from perf_empresas e, generate_series(1, :choferes_por_empresa) as c;
create index on perf_choferes (empresa_i, k);

insert into usuarios (fecha_nacimiento, id, apellido, ci, contrasenia, email, nombre, creado, actualizado)
select
    date '1970-01-01' + (n % 9000),
    usuario_id,
    'Chofer ' || n,
    '91' || lpad(n::text, 6, '0'),
    null,
    'perf.chofer.' || n || '@carga.test',
    'Perf',
    now(),
    now()
from perf_choferes;

insert into choferes (id, usuario_id, creado, actualizado)
select chofer_id, usuario_id, now(), now() from perf_choferes;

insert into choferes_empresas (chofer_id, empresa_id)
select chofer_id, empresa_id from perf_choferes;

\echo 'Vehiculos con PNC e ITV'
create temp table perf_vehiculos on commit drop as
select
    e.i as empresa_i,
    (e.i - 1) * :vehiculos_por_empresa + v as n,
    gen_random_uuid() as id,
    e.id as empresa_id,
    (8000 + random() * 3000)::numeric(12, 3) as peso,
    (20000 + random() * 12000)::numeric(12, 3) as capacidad
from perf_empresas e, generate_series(1, :vehiculos_por_empresa) as v;

insert into vehiculos (capacidad, peso, empresa_id, id, marca, matricula, modelo, creado, actualizado)
select
    capacidad,
    peso,
    empresa_id,
    id,
    (array['Scania', 'Volvo', 'Mercedes-Benz', 'Iveco', 'DAF'])[1 + n % 5],
    -- ZP + al menos 5 digitos (lpad recorta si el numero es mas largo)
    'ZP' || lpad(n::text, greatest(5, length(n::text)), '0'),
    (array['R 450', 'FH 460', 'Actros 2646', 'S-Way', 'XF 480'])[1 + n % 5],
    now(),
    now()
from perf_vehiculos;

-- 90 % habilitados (PNC e ITV vigentes)
insert into permisos_nacionales_circulacion (fecha_vencimiento, id, vehiculo_id, numero, creado, actualizado)
select
    case when random() < 0.9
        then current_date + (30 + random() * 700)::int
        else current_date - (1 + random() * 200)::int
    end,
    gen_random_uuid(),
    id,
    'PNC-ZP' || n,
    now(),
    now()
from perf_vehiculos;

insert into inspecciones_tecnicas_vehiculares (fecha_vencimiento, id, vehiculo_id, creado, actualizado)
select
    case when random() < 0.9
        then current_date + (30 + random() * 350)::int
        else current_date - (1 + random() * 200)::int
    end,
    gen_random_uuid(),
    id,
    now(),
    now()
from perf_vehiculos;

\echo 'Guias'
-- Cada guia cae en un dia al azar de los ultimos 12 meses (FINALIZADA, o
-- NO_REALIZADA el 2 %), salvo un 3 % en los proximos 7 dias (PENDIENTE). Los
-- viajes de hoy quedan EN_CURSO.
create temp table perf_guias on commit drop as
select
    gen_random_uuid() as id,
    v.id as vehiculo_id,
    v.empresa_id,
    v.empresa_i,
    v.capacidad,
    g.dia,
    g.origen,
    (g.origen + 1 + (random() * 10)::int) % 12 as destino,
    g.hora_inicio
from perf_vehiculos v,
    lateral (
        select
            case when random() < 0.03
                then current_date + (1 + random() * 6)::int
                else current_date - (random() * 364)::int
            end as dia,
            (random() * 11)::int as origen,
            interval '6 hours' + random() * interval '10 hours' as hora_inicio,
            v.n as n_vehiculo,
            s
        from generate_series(1, :guias_por_vehiculo) as s
    ) as g;

alter table perf_guias add column estado text;
update perf_guias set estado = case
    when dia > current_date then 'PENDIENTE'
    when dia = current_date then 'EN_CURSO'
    when random() < 0.02 then 'NO_REALIZADA'
    else 'FINALIZADA'
end;
-- Un chofer de la misma empresa
alter table perf_guias add column chofer_k int;
update perf_guias set chofer_k = 1 + (random() * (:choferes_por_empresa - 1))::int;

insert into guias (
    fecha, peso_carga, chofer_id, empresa_id, id, vehiculo_id, destino, origen,
    rubro_cliente, tipo_carga, creado, actualizado, ubicacion_origen,
    ubicacion_destino, estado
)
select
    g.dia,
    round((g.capacidad * (0.4 + random() * 0.55))::numeric, 3),
    c.chofer_id,
    g.empresa_id,
    g.id,
    g.vehiculo_id,
    d.nombre,
    o.nombre,
    (array['AGROPECUARIO', 'ALIMENTOS', 'COMBUSTIBLES', 'CONSTRUCCION', 'FORESTAL', 'OTRO'])[1 + (random() * 5)::int],
    (array['GENERAL', 'GRANEL', 'REFRIGERADA', 'PELIGROSA'])[1 + (random() * 3)::int],
    g.dia - 2 + time '10:00',
    g.dia - 2 + time '10:00',
    st_setsrid(st_makepoint(o.lon, o.lat), 4326),
    st_setsrid(st_makepoint(d.lon, d.lat), 4326),
    g.estado
from perf_guias g
join perf_choferes c on c.empresa_i = g.empresa_i and c.k = g.chofer_k
join perf_ciudades o on o.n = g.origen
join perf_ciudades d on d.n = g.destino;

\echo 'Eventos de viaje'
-- INICIO, CARGA, DESCARGA y FIN (sin FIN si esta en curso). La hora es la
-- de Uruguay (UTC-3).
insert into eventos_viaje (autogenerado, peso, timestamp, guia_id, id, tipo_evento, descripcion, creado, actualizado, ubicacion)
select
    case when e.tipo = 'FIN' then false end,
    case when e.tipo in ('CARGA', 'DESCARGA') then gu.peso_carga end,
    (g.dia + g.hora_inicio) at time zone 'America/Montevideo' + e.desfase,
    g.id,
    gen_random_uuid(),
    e.tipo,
    null,
    (g.dia + g.hora_inicio) at time zone 'America/Montevideo' + e.desfase,
    (g.dia + g.hora_inicio) at time zone 'America/Montevideo' + e.desfase,
    case when e.en_destino
        then st_setsrid(st_makepoint(d.lon, d.lat), 4326)
        else st_setsrid(st_makepoint(o.lon, o.lat), 4326)
    end
from perf_guias g
join guias gu on gu.id = g.id
join perf_ciudades o on o.n = g.origen
join perf_ciudades d on d.n = g.destino
cross join (values
    ('INICIO', interval '0', false),
    ('CARGA', interval '20 minutes', false),
    ('DESCARGA', interval '4 hours', true),
    ('FIN', interval '4 hours 20 minutes', true)
) as e(tipo, desfase, en_destino)
where g.estado = 'FINALIZADA'
    or (g.estado = 'EN_CURSO' and e.tipo in ('INICIO', 'CARGA'));

\echo 'Infracciones, notificaciones, descargos y resoluciones'
create temp table perf_infracciones on commit drop as
select
    gen_random_uuid() as id,
    g.id as guia_id,
    g.empresa_id,
    g.empresa_i,
    g.vehiculo_id,
    g.dia,
    (array['EXCESO_DE_CARGA_EXPLICITO', 'EXCESO_DE_CARGA_IMPLICITO', 'VEHICULO_SIN_HABILITACION_VIGENTE', 'DESVIO_DE_RUTA', 'EVENTO_NO_NOTIFICADO', 'SECUENCIA_DE_EVENTOS_IMPOSIBLE'])[1 + (random() * 5)::int] as tipo,
    random() as azar
from perf_guias g
where g.estado = 'FINALIZADA' and random() < :infracciones_cada_mil / 1000.0;

-- Las de los ultimos 5 dias siguen notificadas o en descargo; las demas,
-- resueltas (60 % confirmadas)
alter table perf_infracciones add column estado text;
update perf_infracciones set estado = case
    when dia >= current_date - 5 and azar < 0.6 then 'NOTIFICADA'
    when dia >= current_date - 5 then 'EN_DESCARGO'
    when azar < 0.6 then 'CONFIRMADA'
    else 'DESESTIMADA'
end;

insert into infracciones (
    empresa_id, id, vehiculo_id, estado, tipo, evidencia, creado, actualizado,
    clave_hecho, limite_descargo, version
)
select
    empresa_id,
    id,
    vehiculo_id,
    estado,
    tipo,
    jsonb_build_object('guiaId', guia_id),
    (dia + 1) + time '12:00',
    (dia + 1) + time '12:00',
    tipo || ':PERF:' || guia_id,
    (dia + 6) + time '12:00',
    0
from perf_infracciones;

insert into notificaciones (leida, timestamp, encargado_empresa_id, id, infraccion_id, creado, actualizado)
select
    i.dia < current_date - 30,
    (i.dia + 1) + time '12:00',
    en.encargado_id,
    gen_random_uuid(),
    i.id,
    (i.dia + 1) + time '12:00',
    (i.dia + 1) + time '12:00'
from perf_infracciones i
join perf_encargados en on en.empresa_id = i.empresa_id;

insert into descargos (fecha, id, infraccion_id, descripcion, creado, actualizado, autor_id)
select i.dia + 3, gen_random_uuid(), i.id, 'Descargo de prueba de performance',
    (i.dia + 3) + time '09:00', (i.dia + 3) + time '09:00', en.usuario_id
from perf_infracciones i
join perf_encargados en on en.empresa_id = i.empresa_id
where i.estado = 'EN_DESCARGO' or (i.estado in ('CONFIRMADA', 'DESESTIMADA') and i.azar < 0.3);

insert into resoluciones (fecha, id, infraccion_id, fundamento, creado, actualizado, autor_id)
select i.dia + 8, gen_random_uuid(), i.id, 'Resolucion de prueba de performance',
    (i.dia + 8) + time '10:00', (i.dia + 8) + time '10:00',
    (select u.id from funcionarios f join usuarios u on u.id = f.usuario_id order by u.ci limit 1)
from perf_infracciones i
where i.estado in ('CONFIRMADA', 'DESESTIMADA');

insert into auditorias_infraccion (timestamp, id, infraccion_id, usuario_id, accion, creado, actualizado, estado_anterior, estado_nuevo)
select (i.dia + 1) + time '12:00', gen_random_uuid(), i.id, null, 'DETECCION',
    (i.dia + 1) + time '12:00', (i.dia + 1) + time '12:00', null, 'NOTIFICADA'
from perf_infracciones i;

commit;

\echo 'Actualizando estadisticas del planificador'
analyze;

select 'empresas' as tabla, count(*) as filas from empresas
union all select 'vehiculos', count(*) from vehiculos
union all select 'guias', count(*) from guias
union all select 'eventos_viaje', count(*) from eventos_viaje
union all select 'infracciones', count(*) from infracciones
union all select 'notificaciones', count(*) from notificaciones
union all select 'usuarios', count(*) from usuarios;
