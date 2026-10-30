-- Datos extra para la pagina de inicio (informacion publica) y la validacion
-- de permisos del frontoffice. NO es una migracion ni lo corre seed.sh: se
-- corre aparte, despues de infra/seed/seed.sh. Idempotente.
--
--   PowerShell:
--   Get-Content infra/seed/informacion-publica.sql | docker compose exec -T postgis psql -U cargauy_app -d cargauy
--
--   Git Bash:
--   docker compose exec -T postgis psql -U cargauy_app -d cargauy < infra/seed/informacion-publica.sql
--
-- La informacion publica solo publica valores con al menos 5 empresas (AC05)
-- y el inicio no muestra una seccion si le falta algun valor. Con las 2
-- empresas de seed.sh no se veria nada, asi que esto agrega 26 empresas
-- ficticias ("Carga Demo NN") que por si solas dejan cada celda con 0 o con
-- al menos 5 empresas. Las de seed.sh solo suman a celdas que ya tienen 5 o
-- mas (Transportes Rodo: Agropecuario; Fletes Nortenos: Forestal):
--
--   Rubros: Agropecuario 6 (1 a 6), Construccion 5 (7 a 11), Alimentos 5
--     (12 a 16), Combustibles 5 (17 a 21), Forestal 5 (22 a 26).
--   Permisos (para la validacion, no se publican): 16 vigentes (1 a 16), 5
--     vencidos (17 a 21) y 5 sin permiso (22 a 26).
--   Viajes finalizados en los ultimos 12 meses: las empresas 1 a 10 todos los
--     meses, las demas solo los ultimos 3. Combustibles hace carga PELIGROSA;
--     el resto se reparte entre GENERAL, GRANEL y REFRIGERADA.
--   Infracciones confirmadas: exceso de carga (empresas 1 a 8), vehiculo sin
--     habilitacion (1 a 6) y desvio de ruta (9 a 13).
--
-- Se puede volver a correr: rubros, permisos y tipos de carga se actualizan
-- (las fechas son relativas al dia en que se corre), asi que una base con una
-- version anterior de este seed queda igual que una nueva.
--
-- Para probar la validacion de permisos (numero de empresa / codigo):
--   219000000001 / PUB-0001  -> vigente
--   219000000017 / PUB-0017  -> vencido
--   219000000001 / OTRO      -> no encontrado
--   219000000022 / PUB-0022  -> no encontrado (la empresa no cargo permiso)
--   214587320019 / TRC-7F3K-92QD -> vigente (Transportes Rodo, de seed.sh)

begin;

insert into empresas (id, numero, nombre, razon_social, direccion, rubro)
select
  md5('pub-empresa-' || n)::uuid,
  '2190000000' || lpad(n::text, 2, '0'),
  'Carga Demo ' || lpad(n::text, 2, '0'),
  'Carga Demo ' || lpad(n::text, 2, '0') || ' S.A.',
  'Ruta ' || (n % 9 + 1) || ' km ' || (n * 17),
  case
    when n <= 6 then 'AGROPECUARIO'
    when n <= 11 then 'CONSTRUCCION'
    when n <= 16 then 'ALIMENTOS'
    when n <= 21 then 'COMBUSTIBLES'
    else 'FORESTAL'
  end
from generate_series(1, 26) as n
on conflict (id) do update set rubro = excluded.rubro;

-- Permisos: 1 a 16 vigentes, 17 a 21 vencidos, 22 a 26 sin permiso
insert into permisos (id, empresa_id, codigo_validacion, fecha_vencimiento)
select
  md5('pub-permiso-' || n)::uuid,
  md5('pub-empresa-' || n)::uuid,
  'PUB-' || lpad(n::text, 4, '0'),
  case
    when n <= 16 then (now() at time zone 'America/Montevideo')::date + 30 * n
    else (now() at time zone 'America/Montevideo')::date - 10 * n
  end
from generate_series(1, 21) as n
on conflict (id) do update set
  codigo_validacion = excluded.codigo_validacion,
  fecha_vencimiento = excluded.fecha_vencimiento;

-- Las versiones anteriores de este seed le daban permiso a empresas que
-- ahora no tienen (22 a 26 no tenian, pero se borra por si acaso)
delete from permisos
where empresa_id in (select md5('pub-empresa-' || n)::uuid from generate_series(22, 26) as n);

-- Entre 2 y 4 vehiculos por empresa
insert into vehiculos (id, matricula, marca, modelo, capacidad, peso, empresa_id)
select
  md5('pub-vehiculo-' || n || '-' || v)::uuid,
  'XPB' || lpad((n * 10 + v)::text, 4, '0'),
  (array['Volvo', 'Scania', 'Mercedes', 'Iveco'])[v],
  (array['FH 460', 'R 450', 'Actros', 'Stralis'])[v],
  20000 + 2000 * ((n + v) % 6),
  8000 + 500 * v,
  md5('pub-empresa-' || n)::uuid
from generate_series(1, 26) as n
cross join generate_series(1, 4) as v
where v <= n % 3 + 2
on conflict do nothing;

-- Viajes finalizados: 1 a 3 por mes por empresa. m = meses hacia atras
with hoy as (select (now() at time zone 'America/Montevideo')::date as d)
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id)
select
  md5('pub-guia-' || n || '-' || m || '-' || k)::uuid,
  least(
    (date_trunc('month', hoy.d) - make_interval(months => m))::date + (n * 3 + k * 7) % 27,
    hoy.d
  ),
  (array['Montevideo', 'Paysandu', 'Rivera', 'Salto'])[n % 4 + 1],
  (array['Fray Bentos', 'Montevideo', 'Colonia', 'Tacuarembo'])[(n + k) % 4 + 1],
  'SRID=4326;POINT(-56.1913 -34.9058)'::geography,
  'SRID=4326;POINT(-57.9667 -31.3833)'::geography,
  case
    when n between 17 and 21 then 'PELIGROSA'
    when n % 3 = 0 then 'GRANEL'
    when n % 3 = 1 then 'GENERAL'
    else 'REFRIGERADA'
  end,
  (array['AGROPECUARIO', 'ALIMENTOS', 'CONSTRUCCION', 'FORESTAL', 'OTRO'])[(n + m) % 5 + 1],
  8000 + (n * 731 + m * 137 + k * 53) % 18000,
  'FINALIZADA',
  md5('pub-empresa-' || n)::uuid
from hoy
cross join generate_series(1, 26) as n
cross join generate_series(0, 11) as m
cross join generate_series(1, 3) as k
where k <= (n + m) % 3 + 1
  and (n <= 10 or m <= 2)
on conflict (id) do update set tipo_carga = excluded.tipo_carga;

-- Infracciones confirmadas en los ultimos meses
insert into infracciones (id, empresa_id, tipo, estado, clave_hecho, evidencia, creado, actualizado)
select
  md5('pub-infraccion-' || t.tipo || '-' || n || '-' || k)::uuid,
  md5('pub-empresa-' || n)::uuid,
  t.tipo,
  'CONFIRMADA',
  'SEED-PUBLICO:' || t.tipo || ':' || n || ':' || k,
  '{}'::jsonb,
  now() - make_interval(days => 20 * n + 5 * k),
  now() - make_interval(days => 20 * n + 5 * k)
from (values
  ('EXCESO_DE_CARGA_EXPLICITO', 1, 8),
  ('VEHICULO_SIN_HABILITACION_VIGENTE', 1, 6),
  ('DESVIO_DE_RUTA', 9, 13)
) as t (tipo, desde, hasta)
cross join generate_series(1, 26) as n
cross join generate_series(1, 2) as k
where n between t.desde and t.hasta
  and k <= n % 2 + 1
on conflict do nothing;

insert into resoluciones (id, infraccion_id, fecha, fundamento)
select md5('pub-resolucion-' || i.id)::uuid, i.id, i.creado::date, 'Datos de prueba de la informacion publica.'
from infracciones i
where i.clave_hecho like 'SEED-PUBLICO:%'
on conflict do nothing;

commit;
