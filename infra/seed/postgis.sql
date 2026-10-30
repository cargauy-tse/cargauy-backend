-- Datos de desarrollo (NO es una migracion de Flyway: no se aplica solo). Lo
-- corre seed.sh junto con los eventos de tracking (mongodb.js) y el contenido
-- de los archivos (archivos/). Idempotente.
--
-- Las fechas son relativas al dia (huso Montevideo) en que se corre por
-- primera vez: las guias pasadas quedan en el pasado y las pendientes en el
-- futuro. Los horarios tienen que coincidir con los de mongodb.js.
--
-- Usuarios internos (contrasenia "password", PBKDF2WithHmacSHA256, mismo
-- formato que HashContrasenia):
--   12345678 Admin Sistemas           administrador
--   38745127 Mariana Pereira Sosa     autoridad
--   41286306 Diego Fernandez Olivera  funcionario
--   45602176 Lucia Rodriguez Mendez   funcionario
-- Usuarios de empresa (sin contrasenia, entran por gub.uy):
--   Transportes Rodo:  encargados 47913585, 55629463, choferes 46829131, 50234764,
--                      43178953, 51862047, 44027191
--   Fletes Nortenos:   encargado 39650414, choferes 37581601, 52418732,
--                      48756025, 40395180, 53109471
--
-- Transportes Rodo tiene permiso de empresa, 3 vehiculos y 9 guias:
--   SBN4821  todo vigente
--   SCK7354  todo vigente
--   IAD2196  PNC vencido hace 20 dias (ITV vigente)
--   G1 hace 18 dias  Montevideo -> Paysandu (Ruta 3)   SBN4821  FINALIZADA
--   G2 hace 12 dias  Montevideo -> Rivera (Ruta 5)     SCK7354  FINALIZADA, con incidente
--   G3 hace 9 dias   Salto -> Montevideo (Ruta 3)      IAD2196  FINALIZADA, con el PNC vencido
--   G4 hace 5 dias   Montevideo -> Colonia (Ruta 1)    SCK7354  FINALIZADA, desvio por Tarariras
--   G5 en 2 dias     Montevideo -> Salto               SBN4821  PENDIENTE
--   G6 en 5 dias     Montevideo -> Melo                SCK7354  PENDIENTE
--   G7 hace 4 dias   Montevideo -> Mercedes (Ruta 1)   SBN4821  FINALIZADA, con una segunda carga de mas
--   G8 hace 15 dias  Montevideo -> Durazno (Ruta 5)    SCK7354  FINALIZADA, bajo carga en Florida sin avisar
--   G9 hace 25 dias  Paysandu -> Montevideo (Ruta 3)   IAD2196  FINALIZADA, descarga mal registrada
-- e infracciones:
--   VIAJE_SIN_GUIA                     SBN4821 hace 3 dias (Montevideo -> Minas sin guia), NOTIFICADA
--   VEHICULO_SIN_HABILITACION_VIGENTE  G3, con descargo, CONFIRMADA
--   DESVIO_DE_RUTA                     G4, con descargo, DESESTIMADA
--   EXCESO_DE_CARGA_EXPLICITO          SBN4821 en G7 (balanza de Ruta 1), con descargo, EN_DESCARGO
--   EXCESO_DE_CARGA_IMPLICITO          G7, NOTIFICADA
--   EVENTO_NO_NOTIFICADO               G8, sin descargo, CONFIRMADA
--   SECUENCIA_DE_EVENTOS_IMPOSIBLE     G9, con descargo, DESESTIMADA
--   VIAJE_SIN_GUIA x5                  hace 75, 61, 47, 33 y 20 dias, CONFIRMADAS
--                                      (dos sin descargo, tres con descargo)
-- y la infraccion recurrente VIAJE_SIN_GUIA_RECURRENTE que se detecto hace
-- 12 dias, al confirmarse la quinta, con esas cinco infracciones.
-- Fletes Nortenos solo tiene su encargado y sus choferes.
--
--   infra/seed/seed.sh

begin;

-- Dia de hoy en Montevideo (la sesion suele estar en UTC: entre las 21 y las
-- 00 de Montevideo, current_date ya adelanto al dia siguiente)
create function pg_temp.dia(dias integer) returns date
language sql stable as $$
    select (now() at time zone 'America/Montevideo')::date + dias
$$;

-- Hora local de Montevideo de ese dia, como instante
create function pg_temp.ts(dias integer, hora time) returns timestamptz
language sql stable as $$
    select (pg_temp.dia(dias) + hora) at time zone 'America/Montevideo'
$$;

-- Instante como texto, mismo formato que Instant.toString()
create function pg_temp.instante(t timestamptz) returns text
language sql immutable as $$
    select to_char(t at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
$$;

-- Evidencia de las infracciones: las posiciones de tracking que genera
-- mongodb.js, en el formato de PosicionTracking.aEvidencia. Una cada 5
-- minutos entre desde y hasta (inclusive), repartidas a velocidad constante
-- sobre el recorrido (interpolacion plana en grados, como puntos() de
-- mongodb.js). Un recorrido de un solo punto es el vehiculo parado
create function pg_temp.posiciones(matricula text, recorrido geometry, desde timestamptz, hasta timestamptz) returns jsonb
language sql immutable as $$
    select jsonb_agg(jsonb_build_object(
               'matricula', matricula,
               'timestamp', pg_temp.instante(desde + n * interval '5 minutes'),
               'ubicacion', jsonb_build_object(
                   'latitud', round(ST_Y(p)::numeric, 6)::float8,
                   'longitud', round(ST_X(p)::numeric, 6)::float8))
           order by n)
    from (select round(extract(epoch from hasta - desde) / 300)::integer as cantidad) c,
         generate_series(0, c.cantidad) as n,
         lateral (select case when GeometryType(recorrido) = 'POINT' then recorrido
                              else ST_LineInterpolatePoint(recorrido, n::float8 / c.cantidad) end as p) x
$$;

-- Posiciones de un viaje por etapas (puntosViaje de mongodb.js): cada etapa
-- va desde el fin de la anterior y su primer punto no se repite
create function pg_temp.posiciones_viaje(matricula text, desde timestamptz, hastas timestamptz[], recorridos geometry[]) returns jsonb
language plpgsql immutable as $$
declare
    resultado jsonb := '[]';
    inicio timestamptz := desde;
    etapa jsonb;
begin
    for i in 1 .. array_length(hastas, 1) loop
        etapa := pg_temp.posiciones(matricula, recorridos[i], inicio, hastas[i]);
        if i > 1 then
            etapa := jsonb_path_query_array(etapa, '$[1 to last]');
        end if;
        resultado := resultado || etapa;
        inicio := hastas[i];
    end loop;
    return resultado;
end
$$;

-- Distancia en metros de una posicion al trazado, igual que
-- Polilineas.distanciaMetros: cada tramo proyectado en un plano tangente
-- centrado en el punto
create function pg_temp.distancia_metros(posicion jsonb, trazado geometry) returns float8
language sql immutable as $$
    with p as (
        select (posicion -> 'ubicacion' ->> 'longitud')::float8 as x0,
               (posicion -> 'ubicacion' ->> 'latitud')::float8 as y0
    ), v as (
        select (d).path[1] as i, ST_X((d).geom) as x, ST_Y((d).geom) as y
        from ST_DumpPoints(trazado) d
    ), s as (
        select radians(a.x - x0) * cos(radians(y0)) * 6371008.8 as ax,
               radians(a.y - y0) * 6371008.8 as ay,
               radians(b.x - x0) * cos(radians(y0)) * 6371008.8 as bx,
               radians(b.y - y0) * 6371008.8 as by_
        from p, v a join v b on b.i = a.i + 1
    )
    select min(sqrt((ax + t * (bx - ax)) ^ 2 + (ay + t * (by_ - ay)) ^ 2))
    from s, lateral (
        select case when (bx - ax) ^ 2 + (by_ - ay) ^ 2 = 0 then 0
                    else greatest(0, least(1, -(ax * (bx - ax) + ay * (by_ - ay)) / ((bx - ax) ^ 2 + (by_ - ay) ^ 2)))
               end as t
    ) tt
$$;

-- Evidencia de VIAJE_SIN_GUIA (AuditoriaTrackingJob): las posiciones del
-- vehiculo en el dia
create function pg_temp.evidencia_viaje_sin_guia(matricula text, dias integer, recorrido geometry, desde time, hasta time) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', matricula,
               'fecha', pg_temp.dia(dias)::text,
               'cantidadEventosTracking', jsonb_array_length(e),
               'eventosTracking', e)
    from pg_temp.posiciones(matricula, recorrido, pg_temp.ts(dias, desde), pg_temp.ts(dias, hasta)) e
$$;

-- Evidencia de VEHICULO_SIN_HABILITACION_VIGENTE (AuditoriaTrackingJob): los
-- vencimientos del PNC y la ITV y las posiciones del vehiculo en el dia
create function pg_temp.evidencia_sin_habilitacion(matricula text, dias integer, vencimiento_pnc date, vencimiento_itv date, posiciones jsonb) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', matricula,
               'fecha', pg_temp.dia(dias)::text,
               'vencimientoPermisoNacionalDeCirculacion', vencimiento_pnc::text,
               'permisoNacionalDeCirculacionVigente', vencimiento_pnc >= pg_temp.dia(dias),
               'vencimientoInspeccionTecnicaVehicular', vencimiento_itv::text,
               'inspeccionTecnicaVehicularVigente', vencimiento_itv >= pg_temp.dia(dias),
               'cantidadEventosTracking', jsonb_array_length(posiciones),
               'eventosTracking', posiciones)
$$;

-- Evidencia de DESVIO_DE_RUTA (ReglasAuditoriaViaje.desvioDeRuta): las
-- posiciones entre el inicio y el fin del viaje contra la ruta esperada de la
-- guia, con la tolerancia de la configuracion. La ruta esperada va como
-- Encoded Polyline (Polilineas.codificar)
create function pg_temp.evidencia_desvio(guia uuid, matricula text, inicio timestamptz, fin timestamptz, posiciones jsonb) returns jsonb
language sql stable as $$
    with c as (
        select tolerancia_desvio_ruta as tolerancia from configuraciones_sistema limit 1
    ), e as (
        select x.ord, x.p, pg_temp.distancia_metros(x.p, r.trazado::geometry) as d
        from rutas_guia r, jsonb_array_elements(posiciones) with ordinality as x(p, ord)
        where r.guia_id = guia
    )
    select jsonb_build_object(
               'guiaId', guia::text,
               'matricula', matricula,
               'inicioViaje', pg_temp.instante(inicio),
               'finViaje', pg_temp.instante(fin),
               'toleranciaMetros', c.tolerancia,
               'mayorDesvioMetros', round(max(e.d)::numeric, 2),
               'posicionesFueraDeTolerancia', count(*) filter (where e.d > c.tolerancia),
               'posicionesAuditadas', count(*),
               'rutaEsperada', (select ST_AsEncodedPolyline(r.trazado::geometry, 5) from rutas_guia r where r.guia_id = guia),
               'eventosTracking', jsonb_agg(e.p || jsonb_build_object('fueraDeTolerancia', e.d > c.tolerancia) order by e.ord))
    from e, c
    group by c.tolerancia
$$;

-- Evento de viaje en la evidencia (ReglasAuditoriaViaje.evento)
create function pg_temp.evento_evidencia(evento uuid) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'id', e.id::text,
               'tipo', e.tipo_evento,
               'timestamp', pg_temp.instante(e.timestamp),
               'guiaId', g.id::text,
               'fechaGuia', g.fecha::text,
               'ubicacion', case when e.ubicacion is null then null
                                 else jsonb_build_object('latitud', ST_Y(e.ubicacion::geometry),
                                                         'longitud', ST_X(e.ubicacion::geometry)) end,
               'peso', e.peso)
    from eventos_viaje e join guias g on g.id = e.guia_id
    where e.id = evento
$$;

create function pg_temp.eventos_evidencia(eventos uuid[]) returns jsonb
language sql stable as $$
    select coalesce(jsonb_agg(pg_temp.evento_evidencia(x.id) order by x.ord), '[]')
    from unnest(eventos) with ordinality as x(id, ord)
$$;

-- Carga que dejan los eventos: las cargas suman y las descargas restan
create function pg_temp.carga(eventos uuid[]) returns numeric
language sql stable as $$
    select coalesce(sum(case when tipo_evento = 'CARGA' then peso else -peso end), 0)
    from eventos_viaje where id = any(eventos) and peso is not null
$$;

-- Base de la evidencia de un viaje (ReglasAuditoriaViaje.evidenciaBase)
create function pg_temp.evidencia_viaje(guia uuid) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'guiaId', g.id::text,
               'matricula', v.matricula,
               'inicioViaje', pg_temp.instante(i.timestamp),
               'finViaje', pg_temp.instante(f.timestamp))
    from guias g
    join vehiculos v on v.id = g.vehiculo_id
    join eventos_viaje i on i.guia_id = g.id and i.tipo_evento = 'INICIO'
    join eventos_viaje f on f.guia_id = g.id and f.tipo_evento = 'FIN'
    where g.id = guia
$$;

-- Evidencia de EXCESO_DE_CARGA_EXPLICITO (AuditoriaPesaje.infraccion): el
-- pesaje mas pesado del dia contra tara + capacidad + tolerancia
create function pg_temp.evidencia_exceso_explicito(vehiculo text, fecha_pesaje timestamptz, peso_registrado numeric) returns jsonb
language sql stable as $$
    select jsonb_build_object(
               'matricula', v.matricula,
               'fechaPesaje', pg_temp.instante(fecha_pesaje),
               'pesoRegistrado', peso_registrado,
               'pesoVehiculo', v.peso,
               'capacidad', v.capacidad,
               'toleranciaKg', c.tolerancia_exceso_carga,
               'pesoMaximoPermitido', v.peso + v.capacidad + c.tolerancia_exceso_carga,
               'exceso', peso_registrado - (v.peso + v.capacidad + c.tolerancia_exceso_carga))
    from vehiculos v, (select tolerancia_exceso_carga from configuraciones_sistema limit 1) c
    where v.matricula = vehiculo
$$;

-- Evidencia de EXCESO_DE_CARGA_IMPLICITO (ReglasAuditoriaViaje.excesoImplicito):
-- las cargas y descargas hasta el momento de mayor carga
create function pg_temp.evidencia_exceso_implicito(guia uuid, eventos uuid[]) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'eventos', pg_temp.eventos_evidencia(eventos),
               'cargaAcumulada', pg_temp.carga(eventos),
               'pesoVehiculo', v.peso,
               'capacidad', v.capacidad,
               'toleranciaKg', c.tolerancia_exceso_carga,
               'cargaMaximaPermitida', v.capacidad + c.tolerancia_exceso_carga,
               'exceso', pg_temp.carga(eventos) - (v.capacidad + c.tolerancia_exceso_carga))
    from guias g join vehiculos v on v.id = g.vehiculo_id,
         (select tolerancia_exceso_carga from configuraciones_sistema limit 1) c
    where g.id = guia
$$;

-- Evidencia de EVENTO_NO_NOTIFICADO (ReglasAuditoriaViaje.eventoNoNotificado):
-- dos pesajes consecutivos del viaje y los eventos entre ellos
create function pg_temp.evidencia_evento_no_notificado(guia uuid, anterior timestamptz, peso_anterior numeric,
                                                       siguiente timestamptz, peso_siguiente numeric) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'pesajeAnterior', jsonb_build_object('fecha', pg_temp.instante(anterior), 'peso', peso_anterior),
               'pesajeSiguiente', jsonb_build_object('fecha', pg_temp.instante(siguiente), 'peso', peso_siguiente),
               'diferencia', peso_siguiente - peso_anterior,
               'toleranciaKg', c.tolerancia_diferencia_peso_balanzas,
               'eventos', pg_temp.eventos_evidencia(array(
                   select id from eventos_viaje
                   where guia_id = guia and timestamp > anterior and timestamp <= siguiente
                   order by timestamp)))
    from (select tolerancia_diferencia_peso_balanzas from configuraciones_sistema limit 1) c
$$;

-- Evidencia de SECUENCIA_DE_EVENTOS_IMPOSIBLE (ReglasAuditoriaViaje.secuenciaImposible)
-- con una inconsistencia: las cargas y descargas desde el inicio hasta la
-- descarga que supera lo que llevaba el vehiculo (el ultimo evento)
create function pg_temp.evidencia_secuencia_imposible(guia uuid, eventos uuid[]) returns jsonb
language sql stable as $$
    select pg_temp.evidencia_viaje(guia) || jsonb_build_object(
               'inconsistencias', jsonb_build_array(jsonb_build_object(
                   'cargaAntes', pg_temp.carga(eventos[1:array_length(eventos, 1) - 1]),
                   'pesoDescargado', (select peso from eventos_viaje where id = eventos[array_length(eventos, 1)]),
                   'eventos', pg_temp.eventos_evidencia(eventos))))
$$;

-- Usuarios
insert into usuarios (id, ci, nombre, apellido, email, contrasenia, fecha_nacimiento) values
  ('00000000-0000-0000-0000-000000000001', '12345678', 'Admin',     'Sistemas',          'admin@carga.uy',     'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1980-01-01'),
  ('00000000-0000-0000-0000-000000000002', '38745127', 'Mariana',   'Pereira Sosa',      'mpereira@carga.uy',  'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1976-04-18'),
  ('00000000-0000-0000-0000-000000000003', '41286306', 'Diego',     'Fernández Olivera', 'dfernandez@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1984-09-02'),
  ('00000000-0000-0000-0000-000000000004', '45602176', 'Lucía',     'Rodríguez Méndez',  'lrodriguez@carga.uy', 'PBKDF2WithHmacSHA256:210000:3/kkql1aVrCWOQqTZuB0vCWfQjAEta/QWkOV/vtDtvI=:WQFQptpUgT/La6YBB9AYAqvFFepbwlGvgEd3lC+7GlI=', '1990-12-11'),
  -- Encargados
  ('00000000-0000-0000-0000-000000000011', '47913585', 'Sebastián', 'Martínez Acosta',   'smartinez@transportesrodo.com.uy', null, '1982-06-25'),
  ('00000000-0000-0000-0000-000000000012', '39650414', 'Valentina', 'Silva Cabrera',     'vsilva@fletesnortenos.com.uy',     null, '1979-03-07'),
  ('00000000-0000-0000-0000-000000000013', '55629463', 'Nicolás',   'Estefan',           'nestefan@transportesrodo.com.uy',  null, '2000-01-01'),
  -- Choferes de Transportes Rodo
  ('00000000-0000-0000-0000-000000000021', '46829131', 'Juan Pablo', 'González Suárez',  'jpgonzalez@transportesrodo.com.uy', null, '1987-01-30'),
  ('00000000-0000-0000-0000-000000000022', '50234764', 'Martín',     'Rodríguez Techera', 'mrodriguez@transportesrodo.com.uy', null, '1993-08-14'),
  ('00000000-0000-0000-0000-000000000023', '43178953', 'Gonzalo',    'Núñez Bentancor',  'gnunez@transportesrodo.com.uy',     null, '1985-11-03'),
  ('00000000-0000-0000-0000-000000000024', '51862047', 'Federico',   'López Píriz',      'flopez@transportesrodo.com.uy',     null, '1995-05-21'),
  ('00000000-0000-0000-0000-000000000025', '44027191', 'Andrés',     'Sánchez Ferreira', 'asanchez@transportesrodo.com.uy',   null, '1983-02-16'),
  -- Choferes de Fletes Nortenos
  ('00000000-0000-0000-0000-000000000031', '37581601', 'Nicolás',    'Díaz Correa',      'ndiaz@fletesnortenos.com.uy',       null, '1975-10-09'),
  ('00000000-0000-0000-0000-000000000032', '52418732', 'Matías',     'Hernández Machado', 'mhernandez@fletesnortenos.com.uy', null, '1997-07-27'),
  ('00000000-0000-0000-0000-000000000033', '48756025', 'Pablo',      'Gómez Viera',      'pgomez@fletesnortenos.com.uy',      null, '1989-04-05'),
  ('00000000-0000-0000-0000-000000000034', '40395180', 'Rodrigo',    'Castro Larrosa',   'rcastro@fletesnortenos.com.uy',     null, '1981-12-19'),
  ('00000000-0000-0000-0000-000000000035', '53109471', 'Emiliano',   'Ramos De León',    'eramos@fletesnortenos.com.uy',      null, '1998-03-28')
on conflict do nothing;

insert into administradores (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001')
on conflict do nothing;

insert into autoridades (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000002')
on conflict do nothing;

insert into funcionarios (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000003'),
  ('10000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

insert into encargados_empresa (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000011'),
  ('10000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000012'),
  ('10000000-0000-0000-0000-000000000013', '00000000-0000-0000-0000-000000000013')
on conflict do nothing;

insert into choferes (id, usuario_id) values
  ('10000000-0000-0000-0000-000000000021', '00000000-0000-0000-0000-000000000021'),
  ('10000000-0000-0000-0000-000000000022', '00000000-0000-0000-0000-000000000022'),
  ('10000000-0000-0000-0000-000000000023', '00000000-0000-0000-0000-000000000023'),
  ('10000000-0000-0000-0000-000000000024', '00000000-0000-0000-0000-000000000024'),
  ('10000000-0000-0000-0000-000000000025', '00000000-0000-0000-0000-000000000025'),
  ('10000000-0000-0000-0000-000000000031', '00000000-0000-0000-0000-000000000031'),
  ('10000000-0000-0000-0000-000000000032', '00000000-0000-0000-0000-000000000032'),
  ('10000000-0000-0000-0000-000000000033', '00000000-0000-0000-0000-000000000033'),
  ('10000000-0000-0000-0000-000000000034', '00000000-0000-0000-0000-000000000034'),
  ('10000000-0000-0000-0000-000000000035', '00000000-0000-0000-0000-000000000035')
on conflict do nothing;

-- Empresas
insert into empresas (id, numero, nombre, razon_social, direccion, rubro) values
  ('20000000-0000-0000-0000-000000000001', '214587320019', 'Transportes Rodó', 'Transportes Rodó S.A.',   'Camino Carrasco 5120, Montevideo', 'AGROPECUARIO'),
  ('20000000-0000-0000-0000-000000000002', '030215640012', 'Fletes Norteños',  'Fletes Norteños S.R.L.', 'Av. Sarandí 845, Rivera',          'FORESTAL')
on conflict do nothing;

insert into encargados_empresa_empresas (empresa_id, encargado_empresa_id) values
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000011'),
  ('20000000-0000-0000-0000-000000000002', '10000000-0000-0000-0000-000000000012'),
  ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000013')
on conflict do nothing;

insert into choferes_empresas (chofer_id, empresa_id) values
  ('10000000-0000-0000-0000-000000000021', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000022', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000023', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000024', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000025', '20000000-0000-0000-0000-000000000001'),
  ('10000000-0000-0000-0000-000000000031', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000032', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000033', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000034', '20000000-0000-0000-0000-000000000002'),
  ('10000000-0000-0000-0000-000000000035', '20000000-0000-0000-0000-000000000002')
on conflict do nothing;

-- Vehiculos de Transportes Rodo
insert into vehiculos (id, matricula, marca, modelo, capacidad, peso, empresa_id) values
  ('30000000-0000-0000-0000-000000000001', 'SBN4821', 'Scania',        'R 450',       30000.000, 9500.000, '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000002', 'SCK7354', 'Volvo',         'FH 460',      28000.000, 9000.000, '20000000-0000-0000-0000-000000000001'),
  ('30000000-0000-0000-0000-000000000003', 'IAD2196', 'Mercedes-Benz', 'Actros 2646', 26000.000, 8800.000, '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Permisos. El de la empresa y los PNC/ITV de cada vehiculo, con su archivo.
-- El PNC de IAD2196 vencio hace 20 dias: la guia G3 circula sin el
insert into permisos (id, codigo_validacion, fecha_vencimiento, empresa_id) values
  ('62000000-0000-0000-0000-000000000001', 'TRC-7F3K-92QD', pg_temp.dia(400), '20000000-0000-0000-0000-000000000001')
on conflict do nothing;

insert into permisos_nacionales_circulacion (id, numero, fecha_vencimiento, vehiculo_id) values
  ('60000000-0000-0000-0000-000000000001', 'PNC-2026-018734', pg_temp.dia(290), '30000000-0000-0000-0000-000000000001'),
  ('60000000-0000-0000-0000-000000000002', 'PNC-2026-021457', pg_temp.dia(150), '30000000-0000-0000-0000-000000000002'),
  ('60000000-0000-0000-0000-000000000003', 'PNC-2025-009362', pg_temp.dia(-20), '30000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into inspecciones_tecnicas_vehiculares (id, fecha_vencimiento, vehiculo_id) values
  ('61000000-0000-0000-0000-000000000001', pg_temp.dia(200), '30000000-0000-0000-0000-000000000001'),
  ('61000000-0000-0000-0000-000000000002', pg_temp.dia(95),  '30000000-0000-0000-0000-000000000002'),
  ('61000000-0000-0000-0000-000000000003', pg_temp.dia(240), '30000000-0000-0000-0000-000000000003')
on conflict do nothing;

-- El contenido de cada archivo esta en infra/seed/archivos/<clave>.pdf
-- (seed.sh lo copia a ./archivos)
insert into archivos (id, clave, nombre, tipo_mime, tamano) values
  ('70000000-0000-0000-0000-000000000001', 'mib3fef0y83ccj6c9w7ds07n9mu3', 'PNC_SBN4821.pdf',         'application/pdf', 853),
  ('70000000-0000-0000-0000-000000000002', '399t46ewwl6brq5rt28oxd34n6jw', 'ITV_SBN4821.pdf',         'application/pdf', 804),
  ('70000000-0000-0000-0000-000000000003', 'c064oevu4y3n2o0u2f1ajxwxn2jt', 'PNC_SCK7354.pdf',         'application/pdf', 853),
  ('70000000-0000-0000-0000-000000000004', '071i32w0owhr1tlckzwxvhgkwpzm', 'ITV_SCK7354.pdf',         'application/pdf', 804),
  ('70000000-0000-0000-0000-000000000005', 'mb9w9twis902thywe7vrz99uf1rw', 'PNC_IAD2196.pdf',         'application/pdf', 855),
  ('70000000-0000-0000-0000-000000000006', 'n5bpl3k6c0hmoyt419evcp46duf9', 'ITV_IAD2196.pdf',         'application/pdf', 817),
  ('70000000-0000-0000-0000-000000000007', 'prnbolj336txeu83ibuurnpk3ey8', 'Permiso_Transportes_Rodo.pdf', 'application/pdf', 798)
on conflict do nothing;

insert into archivos_adjuntos (id, tipo_entidad, entidad_id, nombre, archivo_id, creado) values
  ('71000000-0000-0000-0000-000000000001', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000001', now()),
  ('71000000-0000-0000-0000-000000000002', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000002', now()),
  ('71000000-0000-0000-0000-000000000003', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000002', 'archivo', '70000000-0000-0000-0000-000000000003', now()),
  ('71000000-0000-0000-0000-000000000004', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000002', 'archivo', '70000000-0000-0000-0000-000000000004', now()),
  ('71000000-0000-0000-0000-000000000005', 'PermisoNacionalDeCirculacion', '60000000-0000-0000-0000-000000000003', 'archivo', '70000000-0000-0000-0000-000000000005', now()),
  ('71000000-0000-0000-0000-000000000006', 'InspeccionTecnicaVehicular',   '61000000-0000-0000-0000-000000000003', 'archivo', '70000000-0000-0000-0000-000000000006', now()),
  ('71000000-0000-0000-0000-000000000007', 'Permiso',                      '62000000-0000-0000-0000-000000000001', 'archivo', '70000000-0000-0000-0000-000000000007', now())
on conflict do nothing;

-- Guias. Origen y destino coinciden con el primer y el ultimo punto de
-- tracking de cada viaje (mongodb.js)
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id, creado) values
  ('40000000-0000-0000-0000-000000000001', pg_temp.dia(-18), 'Montevideo', 'Paysandú',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-58.0756 -32.3214)',
   'REFRIGERADA', 'ALIMENTOS',    18500.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000021', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-21, '15:12')),
  ('40000000-0000-0000-0000-000000000002', pg_temp.dia(-12), 'Montevideo', 'Rivera',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-55.5507 -30.9053)',
   'GENERAL',     'CONSTRUCCION', 24000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000022', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-15, '10:47')),
  ('40000000-0000-0000-0000-000000000003', pg_temp.dia(-9),  'Salto',      'Montevideo',
   'SRID=4326;POINT(-57.9612 -31.3880)', 'SRID=4326;POINT(-56.2105 -34.8941)',
   'GRANEL',      'AGROPECUARIO', 21000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000023', '30000000-0000-0000-0000-000000000003', pg_temp.ts(-11, '17:30')),
  ('40000000-0000-0000-0000-000000000004', pg_temp.dia(-5),  'Montevideo', 'Colonia del Sacramento',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-57.8400 -34.4626)',
   'GENERAL',     'ALIMENTOS',    15000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000024', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-7, '09:05')),
  ('40000000-0000-0000-0000-000000000005', pg_temp.dia(2),   'Montevideo', 'Salto',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-57.9612 -31.3880)',
   'GRANEL',      'AGROPECUARIO', 25000.000, 'PENDIENTE',  '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000021', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-1, '11:20')),
  ('40000000-0000-0000-0000-000000000006', pg_temp.dia(5),   'Montevideo', 'Melo',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-54.1837 -32.3703)',
   'PELIGROSA',   'COMBUSTIBLES', 20000.000, 'PENDIENTE',  '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000025', '30000000-0000-0000-0000-000000000002', pg_temp.ts(0, '08:40'))
on conflict do nothing;

-- Ruta esperada de cada guia (en la app sale de Google Routes API). Mismos
-- tramos que los recorridos de mongodb.js, salvo G4: la ruta esperada sigue
-- por Ruta 1 y el viaje se desvio por Tarariras (infraccion DESVIO_DE_RUTA).
-- La distancia es el largo del trazado y la duracion supone 70 km/h
insert into rutas_guia (guia_id, trazado, distancia_km, duracion_segundos, calculada)
select r.guia_id::uuid, r.trazado::geography,
       round((ST_Length(r.trazado::geography) / 1000)::numeric, 3),
       round(ST_Length(r.trazado::geography) / 1000 / 70 * 3600)::integer,
       g.creado
from (values
  -- G1: Montevideo -> Paysandu por Ruta 1 y Ruta 3
  ('40000000-0000-0000-0000-000000000001', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375, -56.8994 -33.5165, -57.6343 -32.6917, -58.0756 -32.3214)'),
  -- G2: Montevideo -> Rivera por Ruta 5
  ('40000000-0000-0000-0000-000000000002', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806, -56.5143 -32.8167, -55.9842 -31.7113, -55.5507 -30.9053)'),
  -- G3: Salto -> Montevideo por Ruta 3
  ('40000000-0000-0000-0000-000000000003', 'SRID=4326;LINESTRING(-57.9612 -31.3880, -58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)'),
  -- G4: Montevideo -> Colonia por Ruta 1 (empalme con Ruta 22, Colonia
  -- Valdense, Rosario, Riachuelo)
  ('40000000-0000-0000-0000-000000000004', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.0432 -34.4198, -57.2340 -34.3683, -57.2397 -34.3400, -57.3542 -34.3260, -57.7300 -34.4400, -57.8400 -34.4626)'),
  -- G5: Montevideo -> Salto por Ruta 3
  ('40000000-0000-0000-0000-000000000005', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375, -56.8994 -33.5165, -57.6343 -32.6917, -58.0756 -32.3214, -57.9612 -31.3880)'),
  -- G6: Montevideo -> Melo por Ruta 8 (Pando, Minas, Jose Pedro Varela, Treinta y Tres)
  ('40000000-0000-0000-0000-000000000006', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.0566 -34.8250, -55.9586 -34.7172, -55.6000 -34.5800, -55.2386 -34.3759, -54.5378 -33.4544, -54.3870 -33.2333, -54.1837 -32.3703)')
) as r (guia_id, trazado)
join guias g on g.id = r.guia_id::uuid
on conflict do nothing;

-- Eventos de viaje de las guias finalizadas. Los inicios y fines delimitan
-- los puntos de tracking de cada viaje (mongodb.js). La ubicacion es la del
-- tracking a esa hora: el inicio y la carga en el origen de la guia, la
-- descarga y el fin en el destino, y los incidentes donde el vehiculo estaba
-- (G2 parado en Durazno, G4 en el empalme de Ruta 1 con Ruta 22)
insert into eventos_viaje (id, tipo_evento, timestamp, peso, descripcion, autogenerado, guia_id, ubicacion) values
  -- G1: Montevideo -> Paysandu
  ('41000000-0000-0000-0000-000000000011', 'INICIO',    pg_temp.ts(-18, '06:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000012', 'CARGA',     pg_temp.ts(-18, '06:20'), 18500.000, null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000013', 'DESCARGA',  pg_temp.ts(-18, '12:10'), 18500.000, null,  null,  '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000014', 'FIN',       pg_temp.ts(-18, '12:40'), null,      null,  false, '40000000-0000-0000-0000-000000000001', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  -- G2: Montevideo -> Rivera, con una pinchadura cerca de Durazno
  ('41000000-0000-0000-0000-000000000021', 'INICIO',    pg_temp.ts(-12, '07:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000022', 'CARGA',     pg_temp.ts(-12, '07:25'), 24000.000, null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000023', 'INCIDENTE', pg_temp.ts(-12, '10:40'), null,
   'Pinchadura de neumático trasero en Ruta 5 km 183, a la altura de Durazno. Se cambió la rueda y se retomó el viaje 35 minutos después.', null, '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  ('41000000-0000-0000-0000-000000000024', 'DESCARGA',  pg_temp.ts(-12, '15:20'), 24000.000, null,  null,  '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-55.5507 -30.9053)'),
  ('41000000-0000-0000-0000-000000000025', 'FIN',       pg_temp.ts(-12, '15:50'), null,      null,  false, '40000000-0000-0000-0000-000000000002', 'SRID=4326;POINT(-55.5507 -30.9053)'),
  -- G3: Salto -> Montevideo, con IAD2196 (PNC vencido)
  ('41000000-0000-0000-0000-000000000031', 'INICIO',    pg_temp.ts(-9, '05:30'),  null,      null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-57.9612 -31.3880)'),
  ('41000000-0000-0000-0000-000000000032', 'CARGA',     pg_temp.ts(-9, '05:50'),  21000.000, null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-57.9612 -31.3880)'),
  ('41000000-0000-0000-0000-000000000033', 'DESCARGA',  pg_temp.ts(-9, '13:30'),  21000.000, null,  null,  '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000034', 'FIN',       pg_temp.ts(-9, '14:00'),  null,      null,  false, '40000000-0000-0000-0000-000000000003', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  -- G4: Montevideo -> Colonia, desviado por Ruta 22 y Ruta 50 (Tarariras)
  ('41000000-0000-0000-0000-000000000041', 'INICIO',    pg_temp.ts(-5, '08:00'),  null,      null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000042', 'CARGA',     pg_temp.ts(-5, '08:20'),  15000.000, null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000043', 'INCIDENTE', pg_temp.ts(-5, '10:05'),  null,
   'Ruta 1 cortada a la altura del km 145 por obras de repavimentación. Policía Caminera desvía el tránsito por Ruta 22 hacia Tarariras.', null, '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.2340 -34.3683)'),
  ('41000000-0000-0000-0000-000000000044', 'DESCARGA',  pg_temp.ts(-5, '11:45'),  15000.000, null,  null,  '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.8400 -34.4626)'),
  ('41000000-0000-0000-0000-000000000045', 'FIN',       pg_temp.ts(-5, '12:10'),  null,      null,  false, '40000000-0000-0000-0000-000000000004', 'SRID=4326;POINT(-57.8400 -34.4626)')
on conflict do nothing;

-- Infracciones de Transportes Rodo. Cada una con la pista de auditoria y el
-- aviso al encargado que habria dejado el ciclo de vida real (ver
-- InfraccionServicio). El plazo de descargo es de 5 dias (configuracion de
-- V11). La evidencia tiene el mismo formato que la que arma cada auditoria y
-- sale de los mismos recorridos que mongodb.js
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, creado, actualizado) values
  -- SBN4821 circulo hace 3 dias sin guia de Montevideo a Minas por Ruta 8:
  -- la detecto la auditoria de tracking de esa noche. Plazo de descargo
  -- abierto
  ('80000000-0000-0000-0000-000000000001', 'VIAJE_SIN_GUIA', 'NOTIFICADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-3),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -3,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.0566 -34.8250, -55.9586 -34.7172, -55.6000 -34.5800, -55.2386 -34.3759)',
     '09:00', '11:30'),
   pg_temp.ts(3, '02:00'), 0,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-2, '02:00'), pg_temp.ts(-2, '02:00')),
  -- G3 con el PNC de IAD2196 vencido (la ITV estaba vigente)
  ('80000000-0000-0000-0000-000000000002', 'VEHICULO_SIN_HABILITACION_VIGENTE', 'CONFIRMADA',
   'VEHICULO_SIN_HABILITACION_VIGENTE:40000000-0000-0000-0000-000000000003',
   pg_temp.evidencia_sin_habilitacion('IAD2196', -9, pg_temp.dia(-20), pg_temp.dia(240),
     pg_temp.posiciones_viaje('IAD2196', pg_temp.ts(-9, '05:30'),
       array[pg_temp.ts(-9, '05:50'), pg_temp.ts(-9, '13:30'), pg_temp.ts(-9, '14:00')],
       array['SRID=4326;POINT(-57.9612 -31.3880)',
             'SRID=4326;LINESTRING(-57.9612 -31.3880, -58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)',
             'SRID=4326;POINT(-56.2105 -34.8941)']::geometry[])),
   pg_temp.ts(-3, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003',
   pg_temp.ts(-8, '02:00'), pg_temp.ts(-2, '10:15')),
  -- G4 se aparto de la ruta por Tarariras: las posiciones entre el empalme
  -- con Ruta 22 y Colonia quedan fuera de la ruta esperada
  ('80000000-0000-0000-0000-000000000003', 'DESVIO_DE_RUTA', 'DESESTIMADA',
   'DESVIO_DE_RUTA:40000000-0000-0000-0000-000000000004',
   pg_temp.evidencia_desvio('40000000-0000-0000-0000-000000000004', 'SCK7354',
     pg_temp.ts(-5, '08:00'), pg_temp.ts(-5, '12:10'),
     pg_temp.posiciones_viaje('SCK7354', pg_temp.ts(-5, '08:00'),
       array[pg_temp.ts(-5, '08:20'), pg_temp.ts(-5, '10:05'), pg_temp.ts(-5, '11:45'), pg_temp.ts(-5, '12:10')],
       array['SRID=4326;POINT(-56.2105 -34.8941)',
             'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.0432 -34.4198, -57.2340 -34.3683)',
             'SRID=4326;LINESTRING(-57.2340 -34.3683, -57.6195 -34.2768, -57.7520 -34.3960, -57.8400 -34.4626)',
             'SRID=4326;POINT(-57.8400 -34.4626)']::geometry[])),
   pg_temp.ts(0, '12:30'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002',
   pg_temp.ts(-5, '12:30'), pg_temp.ts(-1, '11:00'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000002', pg_temp.dia(-6),
   'El permiso nacional de circulación de IAD2196 venció mientras estaba en trámite su renovación ante la DNT (expediente iniciado 10 días antes del vencimiento). Por la demora del organismo el vehículo siguió operando con la constancia de inicio de trámite, que adjuntamos. Solicitamos se considere que la empresa actuó de buena fe.',
   '80000000-0000-0000-0000-000000000002'),
  ('81000000-0000-0000-0000-000000000003', pg_temp.dia(-4),
   'El desvío se debió al corte total de Ruta 1 a la altura del km 145 por obras de repavimentación. La Policía Caminera desvió el tránsito por Ruta 22 y Ruta 50 vía Tarariras, como consta en el incidente registrado por el chofer durante el viaje. Adjuntamos el aviso de corte publicado por el MTOP para ese día.',
   '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000002', pg_temp.dia(-2),
   'Se confirma la infracción. La constancia de inicio de trámite no habilita a circular: a la fecha del viaje el PNC de IAD2196 llevaba 11 días vencido y la normativa exige el permiso vigente. La demora en la renovación no exime a la empresa de no asignar el vehículo a viajes hasta contar con el nuevo permiso.',
   '80000000-0000-0000-0000-000000000002'),
  ('82000000-0000-0000-0000-000000000003', pg_temp.dia(-1),
   'Se desestima la infracción. Se verificó con la Policía Caminera que ese día Ruta 1 estuvo cortada entre los km 140 y 160 y que el desvío oficial era por Ruta 22 y Ruta 50. El recorrido registrado por el tracking coincide con ese desvío y el chofer lo informó como incidente durante el viaje.',
   '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, fundamento, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000011', pg_temp.ts(-2, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 2 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000001', null),
  ('83000000-0000-0000-0000-000000000021', pg_temp.ts(-8, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VEHICULO_SIN_HABILITACION_VIGENTE. Se aviso a 2 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000002', null),
  ('83000000-0000-0000-0000-000000000022', pg_temp.ts(-6, '16:20'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000002'), '80000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000023', pg_temp.ts(-2, '10:15'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000002'), '80000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000031', pg_temp.ts(-5, '12:30'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: DESVIO_DE_RUTA. Se aviso a 2 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000003', null),
  ('83000000-0000-0000-0000-000000000032', pg_temp.ts(-4, '09:40'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000003'), '80000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000033', pg_temp.ts(-1, '11:00'), 'DESESTIMACION', 'EN_DESCARGO', 'DESESTIMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000003'), '80000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

-- Avisos a los encargados de Transportes Rodo. Sebastian Martinez tiene el
-- del viaje sin guia sin leer y los otros dos ya leidos (presento los
-- descargos); Nicolas Estefan tiene los tres sin leer
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000001', pg_temp.ts(-2, '02:00'), false, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000001'),
  ('84000000-0000-0000-0000-000000000002', pg_temp.ts(-8, '02:00'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000002'),
  ('84000000-0000-0000-0000-000000000003', pg_temp.ts(-5, '12:30'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000003'),
  ('84000000-0000-0000-0000-000000000004', pg_temp.ts(-2, '02:00'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000001'),
  ('84000000-0000-0000-0000-000000000005', pg_temp.ts(-8, '02:00'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000002'),
  ('84000000-0000-0000-0000-000000000006', pg_temp.ts(-5, '12:30'), false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000003')
on conflict do nothing;

-- Infraccion recurrente de Transportes Rodo: cinco viajes sin guia
-- confirmados dentro del periodo de 365 dias (configuracion de V11). La
-- detecto InfraccionRecurrenteServicio unos segundos despues de que se
-- confirmara la quinta. El viaje sin guia de hace 3 dias es posterior y queda
-- libre para la proxima recurrente
insert into infracciones_recurrentes (id, tipo, fecha, empresa_id, creado, actualizado) values
  ('85000000-0000-0000-0000-000000000001', 'VIAJE_SIN_GUIA_RECURRENTE', pg_temp.ts(-12, '10:00:02'),
   '20000000-0000-0000-0000-000000000001', pg_temp.ts(-12, '10:00:02'), pg_temp.ts(-12, '10:00:02'))
on conflict do nothing;

-- Los cinco viajes sin guia (tracking en mongodb.js). Cada uno lo detecto la
-- auditoria de tracking de esa noche. La version cuenta la deteccion, el
-- descargo (si hubo), la resolucion y la asociacion a la recurrente, que es
-- tambien su ultima modificacion
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, infraccion_recurrente_id, creado, actualizado) values
  -- SCK7354 Montevideo -> Florida, sin descargo
  ('80000000-0000-0000-0000-000000000004', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SCK7354:' || pg_temp.dia(-75),
   pg_temp.evidencia_viaje_sin_guia('SCK7354', -75,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956)',
     '07:00', '09:00'),
   pg_temp.ts(-69, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-74, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SBN4821 Montevideo -> San Jose de Mayo, con descargo
  ('80000000-0000-0000-0000-000000000005', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-61),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -61,
     'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6977 -34.5832, -56.7134 -34.3375)',
     '14:00', '15:30'),
   pg_temp.ts(-55, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-60, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- IAD2196 Montevideo -> Canelones, sin descargo
  ('80000000-0000-0000-0000-000000000006', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:IAD2196:' || pg_temp.dia(-47),
   pg_temp.evidencia_viaje_sin_guia('IAD2196', -47,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228)',
     '08:00', '09:10'),
   pg_temp.ts(-41, '02:00'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-46, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SCK7354 Montevideo -> Durazno, con descargo
  ('80000000-0000-0000-0000-000000000007', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SCK7354:' || pg_temp.dia(-33),
   pg_temp.evidencia_viaje_sin_guia('SCK7354', -33,
     'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806)',
     '06:30', '09:30'),
   pg_temp.ts(-27, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-32, '02:00'), pg_temp.ts(-12, '10:00:02')),
  -- SBN4821 Montevideo -> Mercedes, con descargo. Su confirmacion disparo la
  -- recurrente
  ('80000000-0000-0000-0000-000000000008', 'VIAJE_SIN_GUIA', 'CONFIRMADA',
   'VIAJE_SIN_GUIA:SBN4821:' || pg_temp.dia(-20),
   pg_temp.evidencia_viaje_sin_guia('SBN4821', -20,
     'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.3519 -34.3133, -57.3769 -33.8935, -58.0306 -33.2524)',
     '07:00', '11:00'),
   pg_temp.ts(-14, '02:00'), 3,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001', '85000000-0000-0000-0000-000000000001',
   pg_temp.ts(-19, '02:00'), pg_temp.ts(-12, '10:00:02'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000005', pg_temp.dia(-58),
   'El viaje a San José era un traslado de la unidad vacía al taller del concesionario para el service de los 300.000 km, no un transporte de carga. Adjuntamos la orden de trabajo del taller con fecha y hora de ingreso.',
   '80000000-0000-0000-0000-000000000005'),
  ('81000000-0000-0000-0000-000000000007', pg_temp.dia(-30),
   'La guía del viaje a Durazno se cargó en el sistema al día siguiente porque el encargado de logística estaba de licencia. La carga y el cliente son los mismos que figuran en la guía G-2026-0412, que adjuntamos.',
   '80000000-0000-0000-0000-000000000007'),
  ('81000000-0000-0000-0000-000000000008', pg_temp.dia(-17),
   'El chofer salió hacia Mercedes con la guía todavía en borrador por un error de comunicación con la oficina. Ya reforzamos el procedimiento interno: ningún vehículo sale sin la confirmación de la guía emitida.',
   '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000004', pg_temp.dia(-68),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara y el tracking registra 25 posiciones de SCK7354 entre Montevideo y Florida sin ninguna guía emitida para ese día.',
   '80000000-0000-0000-0000-000000000004'),
  ('82000000-0000-0000-0000-000000000005', pg_temp.dia(-54),
   'Se confirma la infracción. La orden de trabajo del taller tiene hora de ingreso 17:40, más de dos horas después de que la unidad llegara a San José, y la balanza de Ruta 1 registró carga en el eje trasero. No se acredita que el vehículo circulara vacío.',
   '80000000-0000-0000-0000-000000000005'),
  ('82000000-0000-0000-0000-000000000006', pg_temp.dia(-40),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara y no existe guía para IAD2196 en la fecha del viaje.',
   '80000000-0000-0000-0000-000000000006'),
  ('82000000-0000-0000-0000-000000000007', pg_temp.dia(-26),
   'Se confirma la infracción. La guía debe estar emitida antes de iniciar el viaje: cargarla al día siguiente no regulariza el traslado. La guía G-2026-0412 adjunta corresponde además a otra fecha.',
   '80000000-0000-0000-0000-000000000007'),
  ('82000000-0000-0000-0000-000000000008', pg_temp.dia(-12),
   'Se confirma la infracción. Una guía en borrador no habilita a circular y la propia empresa reconoce que el vehículo salió sin la guía emitida. Se toma nota de las medidas internas adoptadas.',
   '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, fundamento, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000041', pg_temp.ts(-74, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000004', null),
  ('83000000-0000-0000-0000-000000000042', pg_temp.ts(-68, '11:20'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000004'), '80000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000051', pg_temp.ts(-60, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000005', null),
  ('83000000-0000-0000-0000-000000000052', pg_temp.ts(-58, '15:05'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000005'), '80000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000053', pg_temp.ts(-54, '09:50'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000005'), '80000000-0000-0000-0000-000000000005', '00000000-0000-0000-0000-000000000004'),
  ('83000000-0000-0000-0000-000000000061', pg_temp.ts(-46, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000006', null),
  ('83000000-0000-0000-0000-000000000062', pg_temp.ts(-40, '14:30'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000006'), '80000000-0000-0000-0000-000000000006', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000000071', pg_temp.ts(-32, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000007', null),
  ('83000000-0000-0000-0000-000000000072', pg_temp.ts(-30, '11:40'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000007'), '80000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000073', pg_temp.ts(-26, '16:15'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000007'), '80000000-0000-0000-0000-000000000007', '00000000-0000-0000-0000-000000000004'),
  ('83000000-0000-0000-0000-000000000081', pg_temp.ts(-19, '02:00'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: VIAJE_SIN_GUIA. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000008', null),
  ('83000000-0000-0000-0000-000000000082', pg_temp.ts(-17, '10:25'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000008'), '80000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000000083', pg_temp.ts(-12, '10:00'), 'CONFIRMACION', 'EN_DESCARGO', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000008'), '80000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000003')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, fundamento, infraccion_recurrente_id) values
  ('83000000-0000-0000-0000-000000000091', pg_temp.ts(-12, '10:00:02'), 'DETECCION_RECURRENTE',
   'Detectada automaticamente: VIAJE_SIN_GUIA_RECURRENTE. Se contaron 5 infracciones confirmadas de los ultimos 365 dias que no se habian contado para otra recurrente',
   '85000000-0000-0000-0000-000000000001')
on conflict do nothing;

-- Avisos al encargado de los cinco viajes sin guia, ya leidos (la recurrente
-- no genera aviso)
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000401', pg_temp.ts(-74, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000004'),
  ('84000000-0000-0000-0000-000000000501', pg_temp.ts(-60, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000005'),
  ('84000000-0000-0000-0000-000000000601', pg_temp.ts(-46, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000006'),
  ('84000000-0000-0000-0000-000000000701', pg_temp.ts(-32, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000007'),
  ('84000000-0000-0000-0000-000000000801', pg_temp.ts(-19, '02:00'), true, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000008')
on conflict do nothing;

-- Viajes de Transportes Rodo que dejaron infracciones de la auditoria de
-- eventos de viaje y de pesaje. Mismo esquema que G1 a G4: guia, ruta
-- esperada (sin desvios), eventos y tracking en mongodb.js. Los pesajes son
-- del Sistema de Balanzas (no se guardan aca, solo en la evidencia): peso
-- bruto, tara mas carga
insert into guias (id, fecha, origen, destino, ubicacion_origen, ubicacion_destino, tipo_carga, rubro_cliente, peso_carga, estado, empresa_id, chofer_id, vehiculo_id, creado) values
  ('40000000-0000-0000-0000-000000000007', pg_temp.dia(-4),  'Montevideo', 'Mercedes',
   'SRID=4326;POINT(-56.2105 -34.8941)', 'SRID=4326;POINT(-58.0306 -33.2524)',
   'GENERAL',     'ALIMENTOS',    22000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000022', '30000000-0000-0000-0000-000000000001', pg_temp.ts(-6, '14:10')),
  ('40000000-0000-0000-0000-000000000008', pg_temp.dia(-15), 'Montevideo', 'Durazno',
   'SRID=4326;POINT(-56.1645 -34.8695)', 'SRID=4326;POINT(-56.5236 -33.3806)',
   'GENERAL',     'CONSTRUCCION', 20000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000024', '30000000-0000-0000-0000-000000000002', pg_temp.ts(-17, '16:05')),
  ('40000000-0000-0000-0000-000000000009', pg_temp.dia(-25), 'Paysandú',   'Montevideo',
   'SRID=4326;POINT(-58.0756 -32.3214)', 'SRID=4326;POINT(-56.2105 -34.8941)',
   'GRANEL',      'AGROPECUARIO', 12000.000, 'FINALIZADA', '20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000023', '30000000-0000-0000-0000-000000000003', pg_temp.ts(-27, '11:00'))
on conflict do nothing;

insert into rutas_guia (guia_id, trazado, distancia_km, duracion_segundos, calculada)
select r.guia_id::uuid, r.trazado::geography,
       round((ST_Length(r.trazado::geography) / 1000)::numeric, 3),
       round(ST_Length(r.trazado::geography) / 1000 / 70 * 3600)::integer,
       g.creado
from (values
  -- G7: Montevideo -> Mercedes por Ruta 1 y Ruta 2 (Libertad, Rosario, Cardona)
  ('40000000-0000-0000-0000-000000000007', 'SRID=4326;LINESTRING(-56.2105 -34.8941, -56.3509 -34.7902, -56.6195 -34.6331, -57.3519 -34.3133, -57.3769 -33.8935, -58.0306 -33.2524)'),
  -- G8: Montevideo -> Durazno por Ruta 5
  ('40000000-0000-0000-0000-000000000008', 'SRID=4326;LINESTRING(-56.1645 -34.8695, -56.2215 -34.7262, -56.2840 -34.5228, -56.2150 -34.0956, -56.5236 -33.3806)'),
  -- G9: Paysandu -> Montevideo por Ruta 3 y Ruta 1
  ('40000000-0000-0000-0000-000000000009', 'SRID=4326;LINESTRING(-58.0756 -32.3214, -57.6343 -32.6917, -56.8994 -33.5165, -56.7134 -34.3375, -56.6977 -34.5832, -56.3509 -34.7902, -56.2105 -34.8941)')
) as r (guia_id, trazado)
join guias g on g.id = r.guia_id::uuid
on conflict do nothing;

insert into eventos_viaje (id, tipo_evento, timestamp, peso, descripcion, autogenerado, guia_id, ubicacion) values
  -- G7: carga los 22.000 kg de la guia en el puerto y 9.800 kg mas en
  -- Libertad: lleva 31.800 kg en un vehiculo de 30.000 kg de capacidad
  ('41000000-0000-0000-0000-000000000071', 'INICIO',    pg_temp.ts(-4, '07:00'),  null,      null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000072', 'CARGA',     pg_temp.ts(-4, '07:20'),  22000.000, null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000073', 'CARGA',     pg_temp.ts(-4, '08:35'),  9800.000,  null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-56.6195 -34.6331)'),
  ('41000000-0000-0000-0000-000000000074', 'DESCARGA',  pg_temp.ts(-4, '11:30'),  31800.000, null,  null,  '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-58.0306 -33.2524)'),
  ('41000000-0000-0000-0000-000000000075', 'FIN',       pg_temp.ts(-4, '12:00'),  null,      null,  false, '40000000-0000-0000-0000-000000000007', 'SRID=4326;POINT(-58.0306 -33.2524)'),
  -- G8: parado 40 minutos en Florida, donde bajo 6.000 kg sin registrar la
  -- descarga (las balanzas de Ruta 5 antes y despues de Florida lo muestran)
  ('41000000-0000-0000-0000-000000000081', 'INICIO',    pg_temp.ts(-15, '07:00'), null,      null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000082', 'CARGA',     pg_temp.ts(-15, '07:25'), 20000.000, null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.1645 -34.8695)'),
  ('41000000-0000-0000-0000-000000000083', 'INCIDENTE', pg_temp.ts(-15, '09:10'), null,
   'Detención en estación de servicio de Florida para descanso del chofer y control de amarres de la carga.', null, '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.2150 -34.0956)'),
  ('41000000-0000-0000-0000-000000000084', 'DESCARGA',  pg_temp.ts(-15, '11:00'), 20000.000, null,  null,  '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  ('41000000-0000-0000-0000-000000000085', 'FIN',       pg_temp.ts(-15, '11:30'), null,      null,  false, '40000000-0000-0000-0000-000000000008', 'SRID=4326;POINT(-56.5236 -33.3806)'),
  -- G9: carga 12.000 kg, descarga 5.000 en San Jose y registra 9.000 (en vez
  -- de 7.000) en Montevideo
  ('41000000-0000-0000-0000-000000000091', 'INICIO',    pg_temp.ts(-25, '05:30'), null,      null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000092', 'CARGA',     pg_temp.ts(-25, '05:50'), 12000.000, null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-58.0756 -32.3214)'),
  ('41000000-0000-0000-0000-000000000093', 'DESCARGA',  pg_temp.ts(-25, '10:10'), 5000.000,  null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.7134 -34.3375)'),
  ('41000000-0000-0000-0000-000000000094', 'DESCARGA',  pg_temp.ts(-25, '11:50'), 9000.000,  null,  null,  '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.2105 -34.8941)'),
  ('41000000-0000-0000-0000-000000000095', 'FIN',       pg_temp.ts(-25, '12:20'), null,      null,  false, '40000000-0000-0000-0000-000000000009', 'SRID=4326;POINT(-56.2105 -34.8941)')
on conflict do nothing;

-- La auditoria de pesaje corre cada pocos minutos y la de eventos al
-- registrarse el fin del viaje. Encargados avisados: los dos desde que se
-- sumo Nicolas Estefan (ver los de G3 y G4), antes solo Sebastian Martinez
insert into infracciones (id, tipo, estado, clave_hecho, evidencia, limite_descargo, version, empresa_id, vehiculo_id, creado, actualizado) values
  -- G7 paso por la balanza de Ruta 1 (peaje Cufre) con 41.340 kg brutos:
  -- 9.500 de tara mas la carga. Plazo abierto, ya presento el descargo
  ('80000000-0000-0000-0000-000000000009', 'EXCESO_DE_CARGA_EXPLICITO', 'EN_DESCARGO',
   'EXCESO_DE_CARGA_EXPLICITO:SBN4821:' || pg_temp.dia(-4),
   pg_temp.evidencia_exceso_explicito('SBN4821', pg_temp.ts(-4, '09:25'), 41340),
   pg_temp.ts(1, '09:40'), 1,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-4, '09:40'), pg_temp.ts(-2, '15:30')),
  -- G7 segun sus propios eventos: 31.800 kg despues de la carga en Libertad
  ('80000000-0000-0000-0000-000000000010', 'EXCESO_DE_CARGA_IMPLICITO', 'NOTIFICADA',
   'EXCESO_DE_CARGA_IMPLICITO:40000000-0000-0000-0000-000000000007',
   pg_temp.evidencia_exceso_implicito('40000000-0000-0000-0000-000000000007',
     array['41000000-0000-0000-0000-000000000072', '41000000-0000-0000-0000-000000000073']::uuid[]),
   pg_temp.ts(1, '12:00:05'), 0,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000001',
   pg_temp.ts(-4, '12:00:05'), pg_temp.ts(-4, '12:00:05')),
  -- G8: 29.020 kg en la balanza de Canelones y 23.010 en la de Sarandi
  -- Grande, sin una descarga entre medio (solo la detencion en Florida)
  ('80000000-0000-0000-0000-000000000011', 'EVENTO_NO_NOTIFICADO', 'CONFIRMADA',
   'EVENTO_NO_NOTIFICADO:40000000-0000-0000-0000-000000000008',
   pg_temp.evidencia_evento_no_notificado('40000000-0000-0000-0000-000000000008',
     pg_temp.ts(-15, '08:20'), 29020, pg_temp.ts(-15, '10:20'), 23010),
   pg_temp.ts(-10, '11:30:08'), 1,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000002',
   pg_temp.ts(-15, '11:30:08'), pg_temp.ts(-9, '10:45')),
  -- G9: la descarga de 9.000 kg en Montevideo supera los 7.000 que quedaban
  ('80000000-0000-0000-0000-000000000012', 'SECUENCIA_DE_EVENTOS_IMPOSIBLE', 'DESESTIMADA',
   'SECUENCIA_DE_EVENTOS_IMPOSIBLE:40000000-0000-0000-0000-000000000009',
   pg_temp.evidencia_secuencia_imposible('40000000-0000-0000-0000-000000000009',
     array['41000000-0000-0000-0000-000000000092', '41000000-0000-0000-0000-000000000093', '41000000-0000-0000-0000-000000000094']::uuid[]),
   pg_temp.ts(-20, '12:20:06'), 2,
   '20000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000003',
   pg_temp.ts(-25, '12:20:06'), pg_temp.ts(-19, '15:10'))
on conflict do nothing;

insert into descargos (id, fecha, descripcion, infraccion_id) values
  ('81000000-0000-0000-0000-000000000009', pg_temp.dia(-2),
   'Cuestionamos la medición de la balanza del peaje Cufré: el ticket de la balanza del cliente en Mercedes, calibrada por el LATU en setiembre, registró 39.380 kg brutos para la misma unidad dos horas después, por debajo del máximo permitido. Adjuntamos el ticket y el certificado de calibración.',
   '80000000-0000-0000-0000-000000000009'),
  ('81000000-0000-0000-0000-000000000012', pg_temp.dia(-23),
   'La descarga en Montevideo fue de 7.000 kg, no de 9.000: el chofer cometió un error al ingresar el peso en la aplicación. Adjuntamos el remito firmado por el cliente en el puerto, que indica 7.000 kg de soja, y el ticket de la balanza de la terminal.',
   '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

insert into resoluciones (id, fecha, fundamento, infraccion_id) values
  ('82000000-0000-0000-0000-000000000011', pg_temp.dia(-9),
   'Se confirma la infracción. Venció el plazo de descargo sin que la empresa se presentara. Entre las balanzas de Ruta 5 en Canelones y Sarandí Grande el peso bruto de SCK7354 bajó 6.010 kg y el único evento registrado en ese tramo es una detención en Florida, sin ninguna descarga notificada.',
   '80000000-0000-0000-0000-000000000011'),
  ('82000000-0000-0000-0000-000000000012', pg_temp.dia(-19),
   'Se desestima la infracción. El remito firmado por el cliente y el ticket de la balanza de la terminal acreditan una descarga de 7.000 kg en Montevideo, que coincide con lo que quedaba a bordo. La inconsistencia se debe a un error de tipeo del chofer y no a un movimiento de carga no declarado.',
   '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

insert into auditorias_infraccion (id, timestamp, accion, estado_anterior, estado_nuevo, fundamento, infraccion_id, usuario_id) values
  ('83000000-0000-0000-0000-000000000901', pg_temp.ts(-4, '09:40'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: EXCESO_DE_CARGA_EXPLICITO. Se aviso a 2 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000009', null),
  ('83000000-0000-0000-0000-000000000902', pg_temp.ts(-2, '15:30'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000009'), '80000000-0000-0000-0000-000000000009', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000001001', pg_temp.ts(-4, '12:00:05'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: EXCESO_DE_CARGA_IMPLICITO. Se aviso a 2 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000010', null),
  ('83000000-0000-0000-0000-000000001101', pg_temp.ts(-15, '11:30:08'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: EVENTO_NO_NOTIFICADO. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000011', null),
  ('83000000-0000-0000-0000-000000001102', pg_temp.ts(-9, '10:45'), 'CONFIRMACION', 'NOTIFICADA', 'CONFIRMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000011'), '80000000-0000-0000-0000-000000000011', '00000000-0000-0000-0000-000000000003'),
  ('83000000-0000-0000-0000-000000001201', pg_temp.ts(-25, '12:20:06'), 'DETECCION', null, 'NOTIFICADA',
   'Detectada automaticamente: SECUENCIA_DE_EVENTOS_IMPOSIBLE. Se aviso a 1 encargado(s) de la empresa', '80000000-0000-0000-0000-000000000012', null),
  ('83000000-0000-0000-0000-000000001202', pg_temp.ts(-23, '17:05'), 'PRESENTACION_DESCARGO', 'NOTIFICADA', 'EN_DESCARGO',
   (select descripcion from descargos where id = '81000000-0000-0000-0000-000000000012'), '80000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000011'),
  ('83000000-0000-0000-0000-000000001203', pg_temp.ts(-19, '15:10'), 'DESESTIMACION', 'EN_DESCARGO', 'DESESTIMADA',
   (select fundamento from resoluciones where id = '82000000-0000-0000-0000-000000000012'), '80000000-0000-0000-0000-000000000012', '00000000-0000-0000-0000-000000000004')
on conflict do nothing;

-- Sebastian Martinez leyo el del exceso explicito (presento el descargo) y
-- los viejos; el del exceso implicito esta sin leer para los dos
insert into notificaciones (id, timestamp, leida, encargado_empresa_id, infraccion_id) values
  ('84000000-0000-0000-0000-000000000901', pg_temp.ts(-4, '09:40'),     true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000009'),
  ('84000000-0000-0000-0000-000000000902', pg_temp.ts(-4, '09:40'),     false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000009'),
  ('84000000-0000-0000-0000-000000001001', pg_temp.ts(-4, '12:00:05'),  false, '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000010'),
  ('84000000-0000-0000-0000-000000001002', pg_temp.ts(-4, '12:00:05'),  false, '10000000-0000-0000-0000-000000000013', '80000000-0000-0000-0000-000000000010'),
  ('84000000-0000-0000-0000-000000001101', pg_temp.ts(-15, '11:30:08'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000011'),
  ('84000000-0000-0000-0000-000000001201', pg_temp.ts(-25, '12:20:06'), true,  '10000000-0000-0000-0000-000000000011', '80000000-0000-0000-0000-000000000012')
on conflict do nothing;

-- Autor del descargo y de la resolucion: el usuario de su registro de auditoria
update descargos d
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = d.infraccion_id
  and a.accion = 'PRESENTACION_DESCARGO'
  and d.autor_id is null;

update resoluciones r
set autor_id = a.usuario_id
from auditorias_infraccion a
where a.infraccion_id = r.infraccion_id
  and a.accion in ('CONFIRMACION', 'DESESTIMACION')
  and r.autor_id is null;

commit;
