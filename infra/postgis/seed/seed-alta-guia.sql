-- Datos extra para probar el Alta de Guias (CU 3.4.1). Se corre DESPUES de
-- seed.sql. Idempotente. Las fechas son relativas al dia en que se corre.
--
-- ci = cedula con la que entras por gub.uy (tu usuario ya tiene que existir
-- con el rol Encargado de empresa, ver los pasos de prueba):
--
--   docker compose exec -T postgis psql -U cargauy_app -d cargauy -v ci=12345678 < infra/postgis/seed/seed-alta-guia.sql
--
-- Que deja armado:
--   Transportes del Sur: SAB1234 (28.000 kg, todo vigente), SBC5678 (30.000 kg,
--     ITV vence en 5 dias); choferes Carlos (ocupado hoy por la guia del seed)
--     y Lucia (libre).
--   Forestal Rivera: SRV9012 (32.000 kg, todo vigente) y ningun chofer.

begin;

-- ITV
insert into inspecciones_tecnicas_vehiculares (id, vehiculo_id, fecha_vencimiento) values
  ('60000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', current_date + 365),
  ('60000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000002', current_date + 5),
  ('60000000-0000-0000-0000-000000000003', '30000000-0000-0000-0000-000000000003', current_date + 365)
on conflict do nothing;

-- PNC
insert into permisos_nacionales_circulacion (id, vehiculo_id, numero, fecha_vencimiento) values
  ('70000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', 'PNC-0001', current_date + 365),
  ('70000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000002', 'PNC-0002', current_date + 365),
  ('70000000-0000-0000-0000-000000000003', '30000000-0000-0000-0000-000000000003', 'PNC-0003', current_date + 365)
on conflict do nothing;

-- Segundo chofer de Transportes del Sur
insert into usuarios (id, ci, nombre, apellido, email, fecha_nacimiento) values
  ('00000000-0000-0000-0000-000000000006', '66666666', 'Lucia', 'Chofer', 'chofer2@carga.uy', '1995-02-14')
on conflict do nothing;
insert into choferes (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000006')
on conflict do nothing;
insert into choferes_empresas (chofer_id, empresa_id) values
  ('10000000-0000-0000-0000-000000000007', '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Tu usuario de gub.uy como encargado de las dos empresas del seed
insert into encargados_empresa_empresas (empresa_id, encargado_empresa_id)
select e.id, ee.id
from empresas e
cross join encargados_empresa ee
join usuarios u on u.id = ee.usuario_id
where u.ci = :'ci'
  and e.id in ('20000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000002')
on conflict do nothing;

-- Si esto devuelve 0, tu usuario no existe o no tiene el rol Encargado de empresa
select count(*) as empresas_asociadas
from encargados_empresa_empresas eee
join encargados_empresa ee on ee.id = eee.encargado_empresa_id
join usuarios u on u.id = ee.usuario_id
where u.ci = :'ci';

commit;
