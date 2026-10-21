-- Datos de desarrollo (NO es una migracion de Flyway: no se aplica solo).
-- Todos los usuarios tienen contrasenia "password" (PBKDF2WithHmacSHA256, 210000 iteraciones,
-- mismo formato que HashContrasenia). Idempotente: se puede correr varias veces.
--
--   docker compose exec -T postgis psql -U cargauy_app -d cargauy < infra/postgis/seed/seed.sql

begin;

-- Usuarios (uno por rol; el admin es 11111111 / password, y tambien es autoridad)
insert into usuarios (id, ci, nombre, apellido, email, contrasenia, fecha_nacimiento) values
  ('00000000-0000-0000-0000-000000000001', '11111111', 'Admin',   'Sistema', 'admin@carga.uy',    'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1980-01-01'),
  ('00000000-0000-0000-0000-000000000002', '22222222', 'Ana',     'Autoridad', 'autoridad@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1985-03-12'),
  ('00000000-0000-0000-0000-000000000003', '33333333', 'Fabian',  'Funcionario', 'funcionario@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1990-07-23'),
  ('00000000-0000-0000-0000-000000000004', '44444444', 'Elena',   'Encargada', 'encargado@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1988-11-05'),
  ('00000000-0000-0000-0000-000000000005', '55555555', 'Carlos',  'Chofer', 'chofer@carga.uy',     'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1992-05-30')
on conflict do nothing;

insert into administradores (id, usuario_id) values ('10000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001') on conflict do nothing;
insert into autoridades     (id, usuario_id) values ('10000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000002') on conflict do nothing;
insert into autoridades     (id, usuario_id) values ('10000000-0000-0000-0000-000000000006', '00000000-0000-0000-0000-000000000001') on conflict do nothing;
insert into funcionarios    (id, usuario_id) values ('10000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000003') on conflict do nothing;
insert into encargados_empresa (id, usuario_id) values ('10000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000004') on conflict do nothing;
insert into choferes        (id, usuario_id) values ('10000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000005') on conflict do nothing;

-- Empresas
insert into empresas (id, numero, nombre, razon_social, direccion, rubro) values
  ('20000000-0000-0000-0000-000000000001', '210000000001', 'Transportes del Sur', 'Transportes del Sur S.A.', 'Av. Italia 1234, Montevideo', 'ALIMENTOS'),
  ('20000000-0000-0000-0000-000000000002', '210000000002', 'Forestal Rivera',     'Forestal Rivera S.R.L.',   'Ruta 5 km 300, Rivera',        'FORESTAL')
on conflict do nothing;

insert into encargados_empresa_empresas (empresa_id, encargado_empresa_id) values
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000004'),
  ('20000000-0000-0000-0000-000000000002', '10000000-0000-0000-0000-000000000004')
on conflict do nothing;

insert into choferes_empresas (chofer_id, empresa_id) values
  ('10000000-0000-0000-0000-000000000005', '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Vehiculos. SMD7890 es para el escenario de viaje de mas de un dia (ver las
-- guias, mas abajo).
insert into vehiculos (id, matricula, marca, modelo, capacidad, peso, empresa_id) values
  ('30000000-0000-0000-0000-000000000001', 'SAB1234', 'Volvo',    'FH 460',  28000.000, 9000.000,  '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000002', 'SBC5678', 'Scania',   'R 450',   30000.000, 9500.000,  '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000003', 'SRV9012', 'Mercedes', 'Actros',  32000.000, 10000.000, '20000000-0000-0000-0000-000000000002'),
  ('30000000-0000-0000-0000-000000000004', 'SMD7890', 'Iveco',    'Stralis', 26000.000, 8500.000,  '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Guias. La fecha se calcula en huso Montevideo, no en el de la sesion
-- (suele ser UTC): entre las 21 y las 00 (Montevideo), current_date ya
-- adelanto al dia siguiente y desincroniza la guia del dia que audita
-- AuditoriaTrackingJob (que si usa ese huso, ver EventosTrackingRepositorio).
--
-- Ya quedan armadas para probar manualmente esa auditoria (CU 3.4.5):
-- SAB1234 con permisos vigentes (sin infraccion), SRV9012 con el PNC vencido
-- (VEHICULO_SIN_HABILITACION_VIGENTE) y SMD7890 con un viaje que arranco
-- ayer y sigue en curso hoy (prueba que la auditoria mira el EventoInicio
-- real, no g.fecha: ver mas abajo). SBC5678 no tiene guia: es el escenario
-- de VIAJE_SIN_GUIA. La matricula no identificada no necesita datos: alcanza
-- con mandarle a sistema-tracking una matricula que no este aqui.
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id) values
  ('40000000-0000-0000-0000-000000000001', (now() at time zone 'America/Montevideo')::date, 'Montevideo', 'Salto',    'SRID=4326;POINT(-56.1913 -34.9058)', 'SRID=4326;POINT(-57.9667 -31.3833)', 'GENERAL',     'ALIMENTOS', 15000.000, 'EN_CURSO', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000001'),
  ('40000000-0000-0000-0000-000000000002', (now() at time zone 'America/Montevideo')::date, 'Rivera',     'Fray Bentos', 'SRID=4326;POINT(-55.5508 -30.9053)', 'SRID=4326;POINT(-58.2956 -33.1325)', 'GRANEL',   'FORESTAL',  25000.000, 'EN_CURSO', '20000000-0000-0000-0000-000000000002', '10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000003'),
  ('40000000-0000-0000-0000-000000000003', (now() at time zone 'America/Montevideo')::date - 1, 'Montevideo', 'Rivera', 'SRID=4326;POINT(-56.1913 -34.9058)', 'SRID=4326;POINT(-55.5508 -30.9053)', 'GENERAL', 'ALIMENTOS', 18000.000, 'EN_CURSO', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000004')
on conflict do nothing;

-- PNC/ITV vigentes para SAB1234 (escenario A) y SMD7890 (escenario E). Igual
-- que en las guias, la fecha se calcula en huso Montevideo y no con
-- current_date (sesion en UTC): entre las 21 y las 00 Montevideo, un
-- current_date sin ajustar ya esta un dia adelantado.
insert into permisos_nacionales_circulacion (id, numero, fecha_vencimiento, vehiculo_id, creado, actualizado) values
  (gen_random_uuid(), 'PNC-SAB1234', (now() at time zone 'America/Montevideo')::date + interval '1 year', '30000000-0000-0000-0000-000000000001', now(), now()),
  (gen_random_uuid(), 'PNC-SMD7890', (now() at time zone 'America/Montevideo')::date + interval '1 year', '30000000-0000-0000-0000-000000000004', now(), now())
on conflict (vehiculo_id) do update set fecha_vencimiento = excluded.fecha_vencimiento;

insert into inspecciones_tecnicas_vehiculares (id, fecha_vencimiento, vehiculo_id, creado, actualizado) values
  (gen_random_uuid(), (now() at time zone 'America/Montevideo')::date + interval '1 year', '30000000-0000-0000-0000-000000000001', now(), now()),
  (gen_random_uuid(), (now() at time zone 'America/Montevideo')::date + interval '1 year', '30000000-0000-0000-0000-000000000004', now(), now())
on conflict (vehiculo_id) do update set fecha_vencimiento = excluded.fecha_vencimiento;

-- PNC vencido para SRV9012 (escenario C): ITV vigente, PNC no
insert into permisos_nacionales_circulacion (id, numero, fecha_vencimiento, vehiculo_id, creado, actualizado) values
  (gen_random_uuid(), 'PNC-SRV9012', (now() at time zone 'America/Montevideo')::date - interval '1 day', '30000000-0000-0000-0000-000000000003', now(), now())
on conflict (vehiculo_id) do update set fecha_vencimiento = excluded.fecha_vencimiento;

insert into inspecciones_tecnicas_vehiculares (id, fecha_vencimiento, vehiculo_id, creado, actualizado) values
  (gen_random_uuid(), (now() at time zone 'America/Montevideo')::date + interval '1 year', '30000000-0000-0000-0000-000000000003', now(), now())
on conflict (vehiculo_id) do update set fecha_vencimiento = excluded.fecha_vencimiento;

-- Inicio real de cada viaje en curso: la auditoria de tracking usa esto (y,
-- si corresponde, el EventoFin) para saber que dia cubre el viaje, no
-- g.fecha (ver AuditoriaTrackingJob.auditarFecha). El de SMD7890 arranco
-- hace 30 horas (ayer) y sigue sin fin, dentro del periodo maximo de viaje
-- de 48 horas de la configuracion de mas abajo.
insert into eventos_viaje (id, tipo_evento, timestamp, guia_id) values
  (gen_random_uuid(), 'INICIO', now() - interval '6 hours',  '40000000-0000-0000-0000-000000000001'),
  (gen_random_uuid(), 'INICIO', now() - interval '4 hours',  '40000000-0000-0000-0000-000000000002'),
  (gen_random_uuid(), 'INICIO', now() - interval '30 hours', '40000000-0000-0000-0000-000000000003')
on conflict (guia_id) where tipo_evento = 'INICIO' do nothing;

-- Configuracion del sistema (los Duration se guardan en nanosegundos: descargo 5 dias, viaje maximo 48 h, recurrencia 365 dias)
insert into configuraciones_sistema (id, periodo_descargo, periodo_maximo_viaje, tolerancia_desvio_ruta, tolerancia_diferencia_peso_balanzas, tolerancia_exceso_carga, cantidad_infracciones_recurrentes, periodo_infraccion_recurrente)
select '50000000-0000-0000-0000-000000000001', 432000000000000, 172800000000000, 5.00, 100.000, 1000.000, 5, 31536000000000000
where not exists (select 1 from configuraciones_sistema);

commit;
